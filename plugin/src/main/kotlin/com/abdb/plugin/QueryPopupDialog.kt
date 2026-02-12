package com.abdb.plugin

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.EditorTextField
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTabbedPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import java.awt.*
import javax.swing.*
import javax.swing.table.DefaultTableCellRenderer
import javax.swing.table.DefaultTableModel

class QueryPopupDialog(
    private val project: Project,
    private val queryText: String,
    private val isNative: Boolean,
    private val methodName: String
) : DialogWrapper(project, true) {

    private lateinit var queryEditor: EditorTextField
    private lateinit var tabbedPane: JBTabbedPane
    private lateinit var executionPlanTable: JBTable
    private lateinit var indexStatsTable: JBTable
    private lateinit var indexEffectivenessPanel: JPanel
    private lateinit var warningsArea: JBTextArea
    private lateinit var statusLabel: JBLabel

    // Multi-run configuration
    private lateinit var runCountSpinner: JSpinner
    private lateinit var delaySpinner: JSpinner

    // Stats labels (JPanel containers with title and value)
    private lateinit var executionTimeLabel: JPanel
    private lateinit var minTimeLabel: JPanel
    private lateinit var maxTimeLabel: JPanel
    private lateinit var rowsExaminedLabel: JPanel
    private lateinit var rowsReturnedLabel: JPanel
    private lateinit var filterEfficiencyLabel: JPanel
    private lateinit var accessTypeLabel: JPanel
    private lateinit var usedIndexesLabel: JPanel

    init {
        title = "Query Profile — $methodName"
        init()
    }

    override fun createCenterPanel(): JComponent {
        val root = JPanel(BorderLayout())
        root.preferredSize = Dimension(950, 750)

        val splitPane = JSplitPane(JSplitPane.VERTICAL_SPLIT).apply {
            dividerLocation = 180
            resizeWeight = 0.25
        }

        // Top panel: query editor + run button
        val topPanel = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(8)

            val headerPanel = JPanel(BorderLayout()).apply {
                val headerLabel = JBLabel(if (isNative) "Native SQL" else "JPQL").apply {
                    font = font.deriveFont(Font.BOLD)
                }
                add(headerLabel, BorderLayout.WEST)

                // Right side: multi-run controls + run button
                val controlsPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 8, 0)).apply {
                    add(JBLabel("Runs:"))
                    runCountSpinner = JSpinner(SpinnerNumberModel(1, 1, 100, 1)).apply {
                        preferredSize = Dimension(60, 25)
                        toolTipText = "Number of times to run the query"
                    }
                    add(runCountSpinner)

                    add(JBLabel("Delay (ms):"))
                    delaySpinner = JSpinner(SpinnerNumberModel(0, 0, 10000, 100)).apply {
                        preferredSize = Dimension(80, 25)
                        toolTipText = "Delay between runs in milliseconds"
                    }
                    add(delaySpinner)

                    val runButton = JButton("Run Profile").apply {
                        addActionListener { runProfile() }
                    }
                    add(runButton)
                }
                add(controlsPanel, BorderLayout.EAST)
                border = JBUI.Borders.emptyBottom(8)
            }
            add(headerPanel, BorderLayout.NORTH)

            queryEditor = EditorTextField(queryText, project, com.intellij.openapi.fileTypes.PlainTextFileType.INSTANCE).apply {
                setOneLineMode(false)
                preferredSize = Dimension(900, 120)
            }
            add(JBScrollPane(queryEditor), BorderLayout.CENTER)
        }

        // Bottom panel: profile results
        val bottomPanel = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(8)

            // Index Effectiveness panel at top
            indexEffectivenessPanel = createIndexEffectivenessPanel()
            add(indexEffectivenessPanel, BorderLayout.NORTH)

            // Tabbed pane
            tabbedPane = JBTabbedPane().apply {
                // Execution Plan tab
                executionPlanTable = JBTable(DefaultTableModel()).apply {
                    autoResizeMode = JTable.AUTO_RESIZE_ALL_COLUMNS
                }
                addTab("Execution Plan", JBScrollPane(executionPlanTable))

                // Index Statistics tab
                indexStatsTable = JBTable(DefaultTableModel()).apply {
                    autoResizeMode = JTable.AUTO_RESIZE_ALL_COLUMNS
                }
                addTab("Index Statistics", JBScrollPane(indexStatsTable))

                // Warnings tab
                warningsArea = JBTextArea().apply {
                    isEditable = false
                    font = Font(Font.MONOSPACED, Font.PLAIN, 12)
                }
                addTab("Warnings", JBScrollPane(warningsArea))
            }
            add(tabbedPane, BorderLayout.CENTER)

            // Status label
            statusLabel = JBLabel(" ").apply {
                border = JBUI.Borders.emptyTop(8)
            }
            add(statusLabel, BorderLayout.SOUTH)
        }

        splitPane.topComponent = topPanel
        splitPane.bottomComponent = bottomPanel

        root.add(splitPane, BorderLayout.CENTER)
        return root
    }

    private fun createIndexEffectivenessPanel(): JPanel {
        return JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(0, 0, 12, 0)

            val titleLabel = JBLabel("Index & WHERE Clause Effectiveness").apply {
                font = font.deriveFont(Font.BOLD, 14f)
                border = JBUI.Borders.emptyBottom(8)
            }
            add(titleLabel, BorderLayout.NORTH)

            val statsPanel = JPanel(GridLayout(2, 4, 16, 8)).apply {
                border = JBUI.Borders.empty(8)
                background = JBUI.CurrentTheme.ToolWindow.background()

                accessTypeLabel = createStatLabel("Access Type", "—")
                usedIndexesLabel = createStatLabel("Indexes Used", "—")
                executionTimeLabel = createStatLabel("Avg Time", "—")
                minTimeLabel = createStatLabel("Min Time", "—")
                maxTimeLabel = createStatLabel("Max Time", "—")
                rowsExaminedLabel = createStatLabel("Rows Examined", "—")
                rowsReturnedLabel = createStatLabel("Rows Returned", "—")
                filterEfficiencyLabel = createStatLabel("Filter Efficiency", "—")

                add(accessTypeLabel)
                add(usedIndexesLabel)
                add(executionTimeLabel)
                add(minTimeLabel)
                add(maxTimeLabel)
                add(rowsExaminedLabel)
                add(rowsReturnedLabel)
                add(filterEfficiencyLabel)
            }

            val wrapper = JPanel(BorderLayout()).apply {
                border = JBUI.Borders.customLine(JBColor.border(), 1)
                add(statsPanel, BorderLayout.CENTER)
            }
            add(wrapper, BorderLayout.CENTER)
        }
    }

    private fun createStatLabel(title: String, value: String): JPanel {
        return JPanel(BorderLayout()).apply {
            isOpaque = false
            val titleLbl = JBLabel(title).apply {
                foreground = JBColor.GRAY
                font = font.deriveFont(11f)
            }
            val valueLbl = JBLabel(value).apply {
                font = font.deriveFont(Font.BOLD, 13f)
                name = title // Use name to identify for updates
            }
            add(titleLbl, BorderLayout.NORTH)
            add(valueLbl, BorderLayout.CENTER)
        }
    }

    private fun updateStatLabel(panel: JPanel, value: String, color: Color = JBColor.foreground()) {
        val valueLbl = panel.components.filterIsInstance<JBLabel>().lastOrNull()
        valueLbl?.text = value
        valueLbl?.foreground = color
    }

    private fun runProfile() {
        val settings = QueryProfilerSettings.getInstance(project)
        if (!settings.isConfigured) {
            statusLabel.text = "⚠ Database not configured (Settings → Tools → AB-DB Query Profiler)"
            statusLabel.foreground = JBColor.ORANGE
            return
        }

        val sql = queryEditor.text
        if (sql.isBlank()) {
            statusLabel.text = "⚠ Query is empty"
            statusLabel.foreground = JBColor.ORANGE
            return
        }

        val runCount = runCountSpinner.value as Int
        val delayMs = delaySpinner.value as Int

        statusLabel.text = if (runCount > 1) "Running profile ($runCount runs)..." else "Running profile..."
        statusLabel.foreground = JBColor.foreground()
        resetStats()

        ProgressManager.getInstance().run(object : Task.Backgroundable(project, "Profiling query...", true) {
            override fun run(indicator: ProgressIndicator) {
                try {
                    val result = QueryExecutor.profileMultipleRuns(project, settings, sql, runCount, delayMs, indicator)
                    ApplicationManager.getApplication().invokeLater {
                        showProfile(result)
                    }
                } catch (e: Exception) {
                    ApplicationManager.getApplication().invokeLater {
                        statusLabel.text = "✗ Error: ${e.message}"
                        statusLabel.foreground = JBColor.RED
                    }
                }
            }
        })
    }

    private fun resetStats() {
        updateStatLabel(accessTypeLabel, "—")
        updateStatLabel(usedIndexesLabel, "—")
        updateStatLabel(executionTimeLabel, "—")
        updateStatLabel(minTimeLabel, "—")
        updateStatLabel(maxTimeLabel, "—")
        updateStatLabel(rowsExaminedLabel, "—")
        updateStatLabel(rowsReturnedLabel, "—")
        updateStatLabel(filterEfficiencyLabel, "—")
        warningsArea.text = ""
    }

    private fun showProfile(profile: QueryProfile) {
        val eff = profile.indexEffectiveness

        // Access Type - color based on type
        val accessColor = when {
            eff.isFullTableScan -> JBColor.RED
            eff.accessType in listOf("ALL", "SEQ SCAN", "TABLE SCAN") -> JBColor.RED
            eff.accessType in listOf("INDEX", "INDEX SCAN", "RANGE", "REF") -> JBColor.GREEN
            eff.accessType in listOf("EQ_REF", "CONST") -> JBColor.GREEN
            else -> JBColor.ORANGE
        }
        updateStatLabel(accessTypeLabel, eff.accessType, accessColor)

        // Indexes used
        val indexText = if (eff.usedIndexes.isNotEmpty()) eff.usedIndexes.joinToString(", ") else "None"
        val indexColor = if (eff.usedIndexes.isEmpty()) JBColor.RED else JBColor.GREEN
        updateStatLabel(usedIndexesLabel, indexText, indexColor)

        // Execution time (avg)
        val timeColor = when {
            profile.executionTimeMs > 1000 -> JBColor.RED
            profile.executionTimeMs > 100 -> JBColor.ORANGE
            else -> JBColor.foreground()
        }
        val avgLabel = if (profile.runCount > 1) "${profile.executionTimeMs} ms" else "${profile.executionTimeMs} ms"
        updateStatLabel(executionTimeLabel, avgLabel, timeColor)

        // Min/Max times (only meaningful for multi-run)
        if (profile.runCount > 1) {
            updateStatLabel(minTimeLabel, "${profile.minExecutionTimeMs} ms")
            updateStatLabel(maxTimeLabel, "${profile.maxExecutionTimeMs} ms")
        } else {
            updateStatLabel(minTimeLabel, "—")
            updateStatLabel(maxTimeLabel, "—")
        }

        // Rows examined
        updateStatLabel(rowsExaminedLabel, eff.rowsExamined.toString())

        // Rows returned
        updateStatLabel(rowsReturnedLabel, eff.rowsReturned.toString())

        // Filter efficiency
        val efficiencyColor = when {
            eff.filterEfficiency < 10 -> JBColor.RED
            eff.filterEfficiency < 50 -> JBColor.ORANGE
            else -> JBColor.GREEN
        }
        updateStatLabel(filterEfficiencyLabel, String.format("%.1f%%", eff.filterEfficiency), efficiencyColor)

        // Execution plan table
        if (profile.executionPlan.isNotEmpty()) {
            val columns = profile.executionPlan.first().keys.toTypedArray()
            val data = profile.executionPlan.map { row ->
                columns.map { col -> row[col] ?: "" }.toTypedArray()
            }.toTypedArray()
            executionPlanTable.model = DefaultTableModel(data, columns)
        } else {
            executionPlanTable.model = DefaultTableModel(arrayOf(arrayOf("No execution plan available")), arrayOf("Info"))
        }

        // Index statistics table with color coding
        if (profile.indexStats.isNotEmpty()) {
            val indexColumns = arrayOf("TABLE_NAME", "INDEX_NAME", "COLUMN_NAME", "SEQ", "CARDINALITY", "TOTAL_ROWS", "SELECTIVITY", "STATUS")

            // Find redundant indexes
            val redundantIndexes = findRedundantIndexes(profile.indexStats)

            val indexData = profile.indexStats.map { idx ->
                val status = when {
                    redundantIndexes.contains(idx.indexName) -> "⚠ Redundant"
                    idx.selectivity < 0.01 -> "Very low"
                    idx.selectivity < 0.1 -> "Low"
                    else -> "OK"
                }
                arrayOf(
                    idx.tableName,
                    idx.indexName,
                    idx.columnName,
                    idx.seqInIndex.toString(),
                    idx.cardinality.toString(),
                    idx.totalRows.toString(),
                    String.format("%.2f%%", idx.selectivity * 100),
                    status
                )
            }.toTypedArray()

            indexStatsTable.model = DefaultTableModel(indexData, indexColumns)

            // Apply custom renderer for color coding based on selectivity
            indexStatsTable.setDefaultRenderer(Any::class.java, IndexStatsRenderer(redundantIndexes, profile.indexStats))
        } else {
            indexStatsTable.model = DefaultTableModel(arrayOf(arrayOf("No index statistics available")), arrayOf("Info"))
        }

        // Warnings
        if (profile.warnings.isNotEmpty()) {
            warningsArea.text = profile.warnings.joinToString("\n")
            tabbedPane.setTitleAt(2, "Warnings (${profile.warnings.size})")
        } else {
            warningsArea.text = "✓ No warnings - query looks good!"
            tabbedPane.setTitleAt(2, "Warnings")
        }

        // Status
        val statusText = when {
            eff.isFullTableScan -> "⚠ Full table scan detected!"
            eff.filterEfficiency < 10 -> "⚠ Poor filter efficiency"
            eff.usedIndexes.isEmpty() && eff.possibleIndexes.isNotEmpty() -> "⚠ Indexes available but not used"
            else -> "✓ Profile complete"
        }
        statusLabel.text = statusText
        statusLabel.foreground = if (statusText.startsWith("⚠")) JBColor.ORANGE else JBColor.foreground()
    }

    /**
     * Find redundant indexes: single-column indexes where the same column is the leftmost column of a composite index.
     */
    private fun findRedundantIndexes(indexStats: List<IndexInfo>): Set<String> {
        val redundant = mutableSetOf<String>()

        // Group by table
        val byTable = indexStats.groupBy { it.tableName }

        for ((_, indexes) in byTable) {
            // Group by index name to find composite indexes
            val byIndex = indexes.groupBy { it.indexName }

            // Find single-column indexes
            val singleColumnIndexes = byIndex.filter { it.value.size == 1 }

            // Find composite indexes (more than one column)
            val compositeIndexes = byIndex.filter { it.value.size > 1 }

            // Check if any single-column index's column is the leftmost column of a composite index
            for ((singleIndexName, singleIndexCols) in singleColumnIndexes) {
                val singleColumn = singleIndexCols.first().columnName

                for ((_, compositeCols) in compositeIndexes) {
                    // Get the leftmost column (seq_in_index = 1)
                    val leftmostCol = compositeCols.minByOrNull { it.seqInIndex }?.columnName

                    if (leftmostCol == singleColumn) {
                        redundant.add(singleIndexName)
                        break
                    }
                }
            }
        }

        return redundant
    }

    override fun createActions(): Array<Action> {
        return arrayOf(okAction)
    }
}

/**
 * Custom cell renderer for index statistics table with:
 * - Selectivity color coding (dark red for low selectivity, green for high)
 * - Redundant index highlighting (yellow background)
 */
class IndexStatsRenderer(
    private val redundantIndexes: Set<String>,
    private val indexStats: List<IndexInfo>
) : DefaultTableCellRenderer() {

    // Build a map of (tableName, indexName, columnName) -> selectivity for quick lookup
    private val selectivityMap: Map<String, Double> = indexStats.associate {
        "${it.tableName}|${it.indexName}|${it.columnName}" to it.selectivity
    }

    override fun getTableCellRendererComponent(
        table: JTable,
        value: Any?,
        isSelected: Boolean,
        hasFocus: Boolean,
        row: Int,
        column: Int
    ): Component {
        val component = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column)

        if (!isSelected) {
            val tableName = table.getValueAt(row, 0)?.toString() ?: ""
            val indexName = table.getValueAt(row, 1)?.toString() ?: ""
            val columnNameVal = table.getValueAt(row, 2)?.toString() ?: ""
            val columnHeader = table.model.getColumnName(column)

            val key = "$tableName|$indexName|$columnNameVal"
            val selectivity = selectivityMap[key] ?: 0.0

            // Reset defaults
            component.background = Color.WHITE
            component.foreground = Color.BLACK

            // Highlight redundant indexes with yellow background
            if (redundantIndexes.contains(indexName)) {
                component.background = Color(255, 255, 200) // Light yellow
            }

            // Color code SELECTIVITY column based on ratio
            if (columnHeader == "SELECTIVITY") {
                component.foreground = getSelectivityColor(selectivity)
                component.font = component.font.deriveFont(Font.BOLD)
            }

            // Color code status column
            if (columnHeader == "STATUS") {
                val status = value?.toString() ?: ""
                when {
                    status.contains("Redundant") -> {
                        component.foreground = Color(180, 100, 0) // Orange-brown
                        component.font = component.font.deriveFont(Font.BOLD)
                    }
                    status.contains("Very low") -> {
                        component.foreground = Color(139, 0, 0) // Dark red
                        component.font = component.font.deriveFont(Font.BOLD)
                    }
                    status.contains("Low") -> {
                        component.foreground = Color(220, 20, 60) // Crimson
                    }
                    status == "OK" -> {
                        component.foreground = Color(0, 128, 0) // Green
                    }
                }
            }
        }

        return component
    }

    /**
     * Get color for selectivity value (ratio of cardinality to total rows):
     * - Dark red (#8B0000) for very low selectivity (< 1%)
     * - Crimson (#DC143C) for low selectivity (< 5%)
     * - Pink (#FF6B6B) for medium-low selectivity (< 10%)
     * - Orange (#FFA500) for medium selectivity (< 50%)
     * - Green (#228B22) for high selectivity (>= 50%)
     */
    private fun getSelectivityColor(selectivity: Double): Color {
        return when {
            selectivity < 0.01 -> Color(139, 0, 0)       // Dark red - very bad (< 1%)
            selectivity < 0.05 -> Color(220, 20, 60)    // Crimson - bad (< 5%)
            selectivity < 0.10 -> Color(255, 107, 107)  // Pink - not great (< 10%)
            selectivity < 0.50 -> Color(255, 165, 0)    // Orange - medium (< 50%)
            else -> Color(34, 139, 34)                   // Forest green - good (>= 50%)
        }
    }
}

