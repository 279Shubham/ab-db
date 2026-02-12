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
}
