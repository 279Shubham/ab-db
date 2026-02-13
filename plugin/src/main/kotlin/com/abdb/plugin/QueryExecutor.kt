package com.abdb.plugin

import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.OrderEnumerator
import java.net.URL
import java.net.URLClassLoader
import java.sql.Connection
import java.sql.Driver
import java.sql.DriverManager
import java.util.Properties

data class QueryResult(
    val columns: List<String>,
    val rows: List<List<String>>,
    val executionTimeMs: Long = 0,
    val profileData: ProfileData? = null
)

data class ProfileData(
    val executionTimeMs: Long,
    val connectionTimeMs: Long,
    val rowCount: Int,
    val queryType: String
)

data class QueryProfile(
    val executionTimeMs: Long,        // Average execution time (or single run time)
    val minExecutionTimeMs: Long = 0, // Min time across runs
    val maxExecutionTimeMs: Long = 0, // Max time across runs
    val runCount: Int = 1,            // Number of runs
    val connectionTimeMs: Long,
    val rowCount: Int,
    val queryType: String,
    val executionPlan: List<Map<String, String>>,
    val indexStats: List<IndexInfo>,
    val indexEffectiveness: IndexEffectiveness,
    val warnings: List<String> = emptyList(),
    val databaseInfo: DatabaseInfo? = null  // Info about the database where plan was generated
)

data class DatabaseInfo(
    val productName: String,
    val productVersion: String,
    val driverName: String,
    val driverVersion: String
)

data class IndexInfo(
    val tableName: String,
    val indexName: String,
    val columnName: String,
    val seqInIndex: Int,
    val cardinality: Long,
    val totalRows: Long = 0,  // Total rows in the table
    val selectivity: Double = 0.0  // Cardinality / TotalRows (0.0 to 1.0)
)

data class IndexEffectiveness(
    val usedIndexes: List<String>,          // Indexes actually used
    val possibleIndexes: List<String>,      // Indexes that could be used
    val accessType: String,                  // ALL, index, range, ref, eq_ref, const
    val rowsExamined: Long,                  // Rows scanned
    val rowsReturned: Int,                   // Rows returned
    val filterEfficiency: Double,            // % of examined rows that were returned
    val isFullTableScan: Boolean,            // Warning flag
    val isUsingFilesort: Boolean,            // Warning flag
    val isUsingTemporary: Boolean,           // Warning flag
    val warnings: List<String>               // Specific warnings about index usage
)

object QueryExecutor {

    fun execute(project: Project, settings: QueryProfilerSettings, sql: String): QueryResult {
        val connectionStartTime = System.currentTimeMillis()
        val connection = openConnection(project, settings)
        val connectionTimeMs = System.currentTimeMillis() - connectionStartTime

        return connection.use { conn ->
            conn.createStatement().use { stmt ->
                val trimmedSql = sql.trim().trimEnd(';')
                val isQuery = trimmedSql.lowercase().let {
                    it.startsWith("select") || it.startsWith("with") || it.startsWith("show") || it.startsWith("describe") || it.startsWith("explain")
                }

                val queryType = trimmedSql.split("\\s+".toRegex()).firstOrNull()?.uppercase() ?: "UNKNOWN"
                val executionStartTime = System.currentTimeMillis()

                if (isQuery) {
                    stmt.executeQuery(trimmedSql).use { rs ->
                        val executionTimeMs = System.currentTimeMillis() - executionStartTime

                        val meta = rs.metaData
                        val colCount = meta.columnCount
                        val columns = (1..colCount).map { meta.getColumnLabel(it) }
                        val rows = mutableListOf<List<String>>()
                        while (rs.next()) {
                            rows.add((1..colCount).map { rs.getString(it) ?: "NULL" })
                        }

                        val profileData = ProfileData(
                            executionTimeMs = executionTimeMs,
                            connectionTimeMs = connectionTimeMs,
                            rowCount = rows.size,
                            queryType = queryType
                        )

                        QueryResult(columns, rows, executionTimeMs, profileData)
                    }
                } else {
                    val affected = stmt.executeUpdate(trimmedSql)
                    val executionTimeMs = System.currentTimeMillis() - executionStartTime

                    val profileData = ProfileData(
                        executionTimeMs = executionTimeMs,
                        connectionTimeMs = connectionTimeMs,
                        rowCount = affected,
                        queryType = queryType
                    )

                    QueryResult(
                        listOf("Result"),
                        listOf(listOf("$affected row(s) affected")),
                        executionTimeMs,
                        profileData
                    )
                }
            }
        }
    }

    private fun openConnection(project: Project, settings: QueryProfilerSettings): Connection {
        val driverClassName = settings.driverClassName
        val url = settings.databaseUrl
        val user = settings.databaseUser
        val password = settings.databasePassword

        val props = Properties().apply {
            if (user.isNotBlank()) setProperty("user", user)
            if (password.isNotBlank()) setProperty("password", password)
        }

        // Try loading driver from plugin's bundled drivers first
        if (driverClassName.isNotBlank()) {
            try {
                val driverClass = Class.forName(driverClassName, true, this::class.java.classLoader)
                val driver = driverClass.getDeclaredConstructor().newInstance() as Driver
                val conn = driver.connect(url, props)
                if (conn != null) return conn
            } catch (_: ClassNotFoundException) {
                // Driver not bundled with plugin, try project classpath
            }
        }

        // Try loading from project classpath (for custom/project-specific drivers)
        val classpathUrls = collectProjectClasspathUrls(project)
        if (driverClassName.isNotBlank() && classpathUrls.isNotEmpty()) {
            try {
                val classLoader = URLClassLoader(classpathUrls.toTypedArray(), this::class.java.classLoader)
                val driverClass = Class.forName(driverClassName, true, classLoader)
                val driver = driverClass.getDeclaredConstructor().newInstance() as Driver
                val conn = driver.connect(url, props)
                if (conn != null) return conn
            } catch (_: ClassNotFoundException) {
                // Fall through to DriverManager
            }
        }

        // Fallback: try DriverManager directly
        if (driverClassName.isNotBlank()) {
            Class.forName(driverClassName)
        }
        return DriverManager.getConnection(url, user, password)
    }

    private fun collectProjectClasspathUrls(project: Project): List<URL> {
        val urls = mutableListOf<URL>()
        for (module in ModuleManager.getInstance(project).modules) {
            OrderEnumerator.orderEntries(module)
                .recursively()
                .librariesOnly()
                .classes()
                .urls
                .forEach { vfsUrl ->
                    try {
                        // VFS URLs look like jar:///path/to/file.jar!/ — convert to java.net.URL
                        val path = vfsUrl
                            .removePrefix("jar://")
                            .removePrefix("file://")
                            .removeSuffix("!/")
                            .removeSuffix("!")
                        val file = java.io.File(path)
                        if (file.exists()) {
                            urls.add(file.toURI().toURL())
                        }
                    } catch (_: Exception) {
                        // Skip malformed URLs
                    }
                }
        }
        return urls
    }

    /**
     * Profile a query: get execution plan, index stats, and timing without returning results.
     */
    fun profile(project: Project, settings: QueryProfilerSettings, sql: String): QueryProfile {
        val connectionStartTime = System.currentTimeMillis()
        val connection = openConnection(project, settings)
        val connectionTimeMs = System.currentTimeMillis() - connectionStartTime

        return connection.use { conn ->
            val trimmedSql = sql.trim().trimEnd(';')
            val queryType = trimmedSql.split("\\s+".toRegex()).firstOrNull()?.uppercase() ?: "UNKNOWN"

            // Get database info for context
            val databaseInfo = getDatabaseInfo(conn)

            // Get execution plan (without ANALYZE to avoid running twice)
            val executionPlan = getExecutionPlan(conn, trimmedSql, analyze = false)

            // Extract table names from query and get index stats
            val tableNames = extractTableNames(trimmedSql)
            val indexStats = getIndexStatistics(conn, tableNames)

            // Analyze index effectiveness from the execution plan
            val indexEffectiveness = analyzeIndexEffectiveness(conn, executionPlan)

            // Execute the query to get timing and row count
            val executionStartTime = System.currentTimeMillis()
            var rowCount = 0
            val warnings = mutableListOf<String>()

            conn.createStatement().use { stmt ->
                val isQuery = trimmedSql.lowercase().let {
                    it.startsWith("select") || it.startsWith("with")
                }

                if (isQuery) {
                    stmt.executeQuery(trimmedSql).use { rs ->
                        while (rs.next()) {
                            rowCount++
                        }
                    }

                    // Get any warnings
                    var warning = stmt.warnings
                    while (warning != null) {
                        warnings.add(warning.message ?: "Unknown warning")
                        warning = warning.nextWarning
                    }
                }
            }

            val executionTimeMs = System.currentTimeMillis() - executionStartTime

            // Update index effectiveness with actual row count
            val finalIndexEffectiveness = indexEffectiveness.copy(
                rowsReturned = rowCount,
                filterEfficiency = if (indexEffectiveness.rowsExamined > 0)
                    (rowCount.toDouble() / indexEffectiveness.rowsExamined * 100) else 100.0
            )

            QueryProfile(
                executionTimeMs = executionTimeMs,
                minExecutionTimeMs = executionTimeMs,
                maxExecutionTimeMs = executionTimeMs,
                runCount = 1,
                connectionTimeMs = connectionTimeMs,
                rowCount = rowCount,
                queryType = queryType,
                executionPlan = executionPlan,
                indexStats = indexStats,
                indexEffectiveness = finalIndexEffectiveness,
                warnings = warnings + finalIndexEffectiveness.warnings,
                databaseInfo = databaseInfo
            )
        }
    }

    /**
     * Profile a query multiple times with a single connection, returning avg/min/max times.
     */
    fun profileMultipleRuns(
        project: Project,
        settings: QueryProfilerSettings,
        sql: String,
        runCount: Int,
        delayMs: Int,
        indicator: com.intellij.openapi.progress.ProgressIndicator
    ): QueryProfile {
        if (runCount <= 1) {
            return profile(project, settings, sql)
        }

        val connectionStartTime = System.currentTimeMillis()
        val connection = openConnection(project, settings)
        val connectionTimeMs = System.currentTimeMillis() - connectionStartTime

        return connection.use { conn ->
            val trimmedSql = sql.trim().trimEnd(';')
            val queryType = trimmedSql.split("\\s+".toRegex()).firstOrNull()?.uppercase() ?: "UNKNOWN"

            // Get database info for context
            val databaseInfo = getDatabaseInfo(conn)

            // Get execution plan once (before running multiple times)
            val executionPlan = getExecutionPlan(conn, trimmedSql, analyze = false)

            // Extract table names and get index stats
            val tableNames = extractTableNames(trimmedSql)
            val indexStats = getIndexStatistics(conn, tableNames)

            // Analyze index effectiveness
            val indexEffectiveness = analyzeIndexEffectiveness(conn, executionPlan)

            val executionTimes = mutableListOf<Long>()
            var rowCount = 0
            val warnings = mutableListOf<String>()
            val isQuery = trimmedSql.lowercase().let {
                it.startsWith("select") || it.startsWith("with")
            }

            // Run the query multiple times
            for (i in 1..runCount) {
                if (indicator.isCanceled) break
                indicator.fraction = i.toDouble() / runCount
                indicator.text = "Run $i of $runCount..."

                val executionStartTime = System.currentTimeMillis()

                conn.createStatement().use { stmt ->
                    if (isQuery) {
                        stmt.executeQuery(trimmedSql).use { rs ->
                            var count = 0
                            while (rs.next()) {
                                count++
                            }
                            if (i == 1) rowCount = count // Use first run's row count
                        }
                    }
                }

                val executionTimeMs = System.currentTimeMillis() - executionStartTime
                executionTimes.add(executionTimeMs)

                // Delay between runs (except after last run)
                if (i < runCount && delayMs > 0) {
                    Thread.sleep(delayMs.toLong())
                }
            }

            // Calculate avg/min/max
            val avgTime = if (executionTimes.isNotEmpty()) executionTimes.average().toLong() else 0L
            val minTime = executionTimes.minOrNull() ?: 0L
            val maxTime = executionTimes.maxOrNull() ?: 0L

            // Update index effectiveness with actual row count
            val finalIndexEffectiveness = indexEffectiveness.copy(
                rowsReturned = rowCount,
                filterEfficiency = if (indexEffectiveness.rowsExamined > 0)
                    (rowCount.toDouble() / indexEffectiveness.rowsExamined * 100) else 100.0
            )

            QueryProfile(
                executionTimeMs = avgTime,
                minExecutionTimeMs = minTime,
                maxExecutionTimeMs = maxTime,
                runCount = executionTimes.size,
                connectionTimeMs = connectionTimeMs,
                rowCount = rowCount,
                queryType = queryType,
                executionPlan = executionPlan,
                indexStats = indexStats,
                indexEffectiveness = finalIndexEffectiveness,
                warnings = warnings + finalIndexEffectiveness.warnings,
                databaseInfo = databaseInfo
            )
        }
    }

    private fun getDatabaseInfo(conn: Connection): DatabaseInfo {
        val meta = conn.metaData
        return DatabaseInfo(
            productName = meta.databaseProductName ?: "Unknown",
            productVersion = meta.databaseProductVersion ?: "Unknown",
            driverName = meta.driverName ?: "Unknown",
            driverVersion = meta.driverVersion ?: "Unknown"
        )
    }

    private fun analyzeIndexEffectiveness(conn: Connection, plan: List<Map<String, String>>): IndexEffectiveness {
        val dbProductName = conn.metaData.databaseProductName.lowercase()

        val usedIndexes = mutableListOf<String>()
        val possibleIndexes = mutableListOf<String>()
        var accessType = "UNKNOWN"
        var rowsExamined = 0L
        var isFullTableScan = false
        var isUsingFilesort = false
        var isUsingTemporary = false
        val warnings = mutableListOf<String>()

        when {
            dbProductName.contains("mysql") || dbProductName.contains("mariadb") -> {
                for (row in plan) {
                    // Access type (type column)
                    row["type"]?.let { type ->
                        accessType = type.uppercase()
                        if (type.equals("ALL", ignoreCase = true)) {
                            isFullTableScan = true
                            warnings.add("⚠ Full table scan detected - no index used")
                        }
                    }

                    // Used index
                    row["key"]?.let { key ->
                        if (key.isNotBlank() && key != "NULL") {
                            usedIndexes.add(key)
                        }
                    }

                    // Possible indexes
                    row["possible_keys"]?.let { keys ->
                        if (keys.isNotBlank() && keys != "NULL") {
                            possibleIndexes.addAll(keys.split(",").map { it.trim() })
                        }
                    }

                    // Rows examined
                    row["rows"]?.let { rows ->
                        rowsExamined += rows.toLongOrNull() ?: 0
                    }

                    // Extra info
                    row["Extra"]?.let { extra ->
                        if (extra.contains("Using filesort", ignoreCase = true)) {
                            isUsingFilesort = true
                            warnings.add("⚠ Using filesort - consider adding index for ORDER BY")
                        }
                        if (extra.contains("Using temporary", ignoreCase = true)) {
                            isUsingTemporary = true
                            warnings.add("⚠ Using temporary table - query may be slow on large data")
                        }
                        if (extra.contains("Using where", ignoreCase = true) && usedIndexes.isEmpty()) {
                            warnings.add("⚠ WHERE clause not using index - filtering done after fetch")
                        }
                        if (extra.contains("Using index", ignoreCase = true)) {
                            // This is good - covering index
                        }
                    }

                    // Check if possible indexes exist but none used
                    if (possibleIndexes.isNotEmpty() && usedIndexes.isEmpty()) {
                        warnings.add("⚠ Indexes exist (${possibleIndexes.joinToString()}) but none used")
                    }
                }
            }
            dbProductName.contains("postgresql") -> {
                for (row in plan) {
                    val planText = row.values.firstOrNull() ?: ""

                    // Check for Seq Scan (full table scan)
                    if (planText.contains("Seq Scan", ignoreCase = true)) {
                        isFullTableScan = true
                        accessType = "SEQ SCAN"
                        warnings.add("⚠ Sequential scan detected - no index used")
                    }

                    // Check for Index Scan
                    if (planText.contains("Index Scan", ignoreCase = true) ||
                        planText.contains("Index Only Scan", ignoreCase = true)) {
                        accessType = "INDEX SCAN"
                        val indexMatch = Regex("""using (\w+)""", RegexOption.IGNORE_CASE).find(planText)
                        indexMatch?.groupValues?.get(1)?.let { usedIndexes.add(it) }
                    }

                    // Check for Sort
                    if (planText.contains("Sort ", ignoreCase = true)) {
                        isUsingFilesort = true
                        warnings.add("⚠ Sort operation detected - consider index for ORDER BY")
                    }

                    // Extract rows
                    val rowsMatch = Regex("""rows=(\d+)""").find(planText)
                    rowsMatch?.groupValues?.get(1)?.toLongOrNull()?.let { rowsExamined += it }
                }
            }
            dbProductName.contains("h2") -> {
                for (row in plan) {
                    val planText = row.values.firstOrNull() ?: ""

                    if (planText.contains("tableScan", ignoreCase = true)) {
                        isFullTableScan = true
                        accessType = "TABLE SCAN"
                        warnings.add("⚠ Table scan detected - no index used")
                    }
                    if (planText.contains("index", ignoreCase = true)) {
                        accessType = "INDEX"
                    }
                }
            }
        }

        return IndexEffectiveness(
            usedIndexes = usedIndexes.distinct(),
            possibleIndexes = possibleIndexes.distinct(),
            accessType = accessType,
            rowsExamined = rowsExamined,
            rowsReturned = 0, // Will be updated after query execution
            filterEfficiency = 0.0, // Will be calculated after
            isFullTableScan = isFullTableScan,
            isUsingFilesort = isUsingFilesort,
            isUsingTemporary = isUsingTemporary,
            warnings = warnings
        )
    }

    private fun getExecutionPlan(conn: Connection, sql: String, analyze: Boolean = true): List<Map<String, String>> {
        val dbProductName = conn.metaData.databaseProductName.lowercase()

        // EXPLAIN ANALYZE actually runs the query and shows real execution stats
        // EXPLAIN only shows the planned execution (estimates)
        val explainSql = when {
            dbProductName.contains("mysql") || dbProductName.contains("mariadb") -> {
                if (analyze) "EXPLAIN ANALYZE $sql" else "EXPLAIN $sql"
            }
            dbProductName.contains("postgresql") -> {
                if (analyze) "EXPLAIN (ANALYZE true, BUFFERS true, FORMAT TEXT) $sql"
                else "EXPLAIN (ANALYZE false, FORMAT TEXT) $sql"
            }
            dbProductName.contains("h2") -> {
                if (analyze) "EXPLAIN ANALYZE $sql" else "EXPLAIN $sql"
            }
            else -> "EXPLAIN $sql"
        }

        val plan = mutableListOf<Map<String, String>>()
        conn.createStatement().use { stmt ->
            stmt.executeQuery(explainSql).use { rs ->
                val meta = rs.metaData
                val colCount = meta.columnCount
                val columns = (1..colCount).map { meta.getColumnLabel(it) }

                while (rs.next()) {
                    val row = mutableMapOf<String, String>()
                    columns.forEachIndexed { index, colName ->
                        row[colName] = rs.getString(index + 1) ?: ""
                    }
                    plan.add(row)
                }
            }
        }
        return plan
    }

    private fun extractTableNames(sql: String): List<String> {
        // Simple regex to extract table names after FROM and JOIN
        val pattern = Regex("""(?:FROM|JOIN)\s+[`"]?(\w+)[`"]?""", RegexOption.IGNORE_CASE)
        return pattern.findAll(sql).map { it.groupValues[1] }.distinct().toList()
    }

    private fun getIndexStatistics(conn: Connection, tableNames: List<String>): List<IndexInfo> {
        if (tableNames.isEmpty()) return emptyList()

        val dbProductName = conn.metaData.databaseProductName.lowercase()
        val indexStats = mutableListOf<IndexInfo>()

        when {
            dbProductName.contains("mysql") || dbProductName.contains("mariadb") -> {
                for (tableName in tableNames) {
                    try {
                        // First get total row count for the table
                        var totalRows = 0L
                        conn.createStatement().use { stmt ->
                            stmt.executeQuery("SELECT COUNT(*) FROM `$tableName`").use { rs ->
                                if (rs.next()) {
                                    totalRows = rs.getLong(1)
                                }
                            }
                        }

                        conn.createStatement().use { stmt ->
                            stmt.executeQuery("SHOW INDEX FROM `$tableName`").use { rs ->
                                while (rs.next()) {
                                    val cardinality = rs.getLong("Cardinality")
                                    val selectivity = if (totalRows > 0) cardinality.toDouble() / totalRows else 0.0
                                    indexStats.add(IndexInfo(
                                        tableName = rs.getString("Table") ?: tableName,
                                        indexName = rs.getString("Key_name") ?: "",
                                        columnName = rs.getString("Column_name") ?: "",
                                        seqInIndex = rs.getInt("Seq_in_index"),
                                        cardinality = cardinality,
                                        totalRows = totalRows,
                                        selectivity = selectivity
                                    ))
                                }
                            }
                        }
                    } catch (_: Exception) {
                        // Table might not exist or no permission
                    }
                }
            }
            dbProductName.contains("postgresql") -> {
                for (tableName in tableNames) {
                    try {
                        // First get total row count
                        var totalRows = 0L
                        conn.createStatement().use { stmt ->
                            stmt.executeQuery("SELECT COUNT(*) FROM \"$tableName\"").use { rs ->
                                if (rs.next()) {
                                    totalRows = rs.getLong(1)
                                }
                            }
                        }

                        val indexQuery = """
                            SELECT 
                                t.relname AS table_name,
                                i.relname AS index_name,
                                a.attname AS column_name,
                                array_position(ix.indkey, a.attnum) AS seq_in_index,
                                COALESCE(s.n_distinct, 0)::bigint AS cardinality
                            FROM pg_class t
                            JOIN pg_index ix ON t.oid = ix.indrelid
                            JOIN pg_class i ON i.oid = ix.indexrelid
                            JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY(ix.indkey)
                            LEFT JOIN pg_stats s ON s.tablename = t.relname AND s.attname = a.attname
                            WHERE t.relname = '$tableName'
                            ORDER BY i.relname, array_position(ix.indkey, a.attnum)
                        """.trimIndent()

                        conn.createStatement().use { stmt ->
                            stmt.executeQuery(indexQuery).use { rs ->
                                while (rs.next()) {
                                    val cardinality = rs.getLong("cardinality")
                                    val selectivity = if (totalRows > 0) cardinality.toDouble() / totalRows else 0.0
                                    indexStats.add(IndexInfo(
                                        tableName = rs.getString("table_name") ?: tableName,
                                        indexName = rs.getString("index_name") ?: "",
                                        columnName = rs.getString("column_name") ?: "",
                                        seqInIndex = rs.getInt("seq_in_index"),
                                        cardinality = cardinality,
                                        totalRows = totalRows,
                                        selectivity = selectivity
                                    ))
                                }
                            }
                        }
                    } catch (_: Exception) {
                        // Table might not exist or no permission
                    }
                }
            }
            dbProductName.contains("h2") -> {
                for (tableName in tableNames) {
                    try {
                        // First get total row count
                        var totalRows = 0L
                        conn.createStatement().use { stmt ->
                            stmt.executeQuery("SELECT COUNT(*) FROM \"${tableName.uppercase()}\"").use { rs ->
                                if (rs.next()) {
                                    totalRows = rs.getLong(1)
                                }
                            }
                        }

                        conn.createStatement().use { stmt ->
                            stmt.executeQuery("""
                                SELECT TABLE_NAME, INDEX_NAME, COLUMN_NAME, ORDINAL_POSITION, CARDINALITY
                                FROM INFORMATION_SCHEMA.INDEX_COLUMNS
                                WHERE TABLE_NAME = '${tableName.uppercase()}'
                            """.trimIndent()).use { rs ->
                                while (rs.next()) {
                                    val cardinality = rs.getLong("CARDINALITY")
                                    val selectivity = if (totalRows > 0) cardinality.toDouble() / totalRows else 0.0
                                    indexStats.add(IndexInfo(
                                        tableName = rs.getString("TABLE_NAME") ?: tableName,
                                        indexName = rs.getString("INDEX_NAME") ?: "",
                                        columnName = rs.getString("COLUMN_NAME") ?: "",
                                        seqInIndex = rs.getInt("ORDINAL_POSITION"),
                                        cardinality = cardinality,
                                        totalRows = totalRows,
                                        selectivity = selectivity
                                    ))
                                }
                            }
                        }
                    } catch (_: Exception) {
                        // Table might not exist
                    }
                }
            }
        }

        return indexStats
    }
}
