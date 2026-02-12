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

    private lateinit var queryEditorA: EditorTextField
    private lateinit var queryEditorB: EditorTextField
    private lateinit var queryBPanel: JPanel
    private lateinit var tabbedPane: JBTabbedPane
    private lateinit var executionPlanTable: JBTable
    private lateinit var indexStatsTable: JBTable
    private lateinit var warningsArea: JBTextArea
    private lateinit var statusLabel: JBLabel
    private lateinit var comparisonPanel: JPanel

    // Multi-run configuration
    private lateinit var runCountSpinner: JSpinner
    private lateinit var delaySpinner: JSpinner
    private lateinit var abTestCheckbox: JCheckBox

    // Stats labels for Query A
    private lateinit var executionTimeLabelA: JPanel
    private lateinit var minTimeLabelA: JPanel
    private lateinit var maxTimeLabelA: JPanel
    private lateinit var rowsExaminedLabelA: JPanel
    private lateinit var rowsReturnedLabelA: JPanel
    private lateinit var filterEfficiencyLabelA: JPanel
    private lateinit var accessTypeLabelA: JPanel
    private lateinit var usedIndexesLabelA: JPanel

    // Stats labels for Query B
    private lateinit var executionTimeLabelB: JPanel
    private lateinit var minTimeLabelB: JPanel
    private lateinit var maxTimeLabelB: JPanel
    private lateinit var rowsExaminedLabelB: JPanel
    private lateinit var rowsReturnedLabelB: JPanel
    private lateinit var filterEfficiencyLabelB: JPanel
    private lateinit var accessTypeLabelB: JPanel
    private lateinit var usedIndexesLabelB: JPanel

    init {
        title = "Query Profile — $methodName"
        init()
    }

    override fun createCenterPanel(): JComponent {
        val root = JPanel(BorderLayout())
        root.preferredSize = Dimension(1100, 850)

        val splitPane = JSplitPane(JSplitPane.VERTICAL_SPLIT).apply {
            dividerLocation = 250
            resizeWeight = 0.30
        }

        // Top panel: query editors + controls
        val topPanel = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(8)

            // Header with controls
            val headerPanel = JPanel(BorderLayout()).apply {
                val leftPanel = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
                    add(JBLabel(if (isNative) "Native SQL" else "JPQL").apply {
                        font = font.deriveFont(Font.BOLD)
                    })

                    abTestCheckbox = JCheckBox("A/B Test Mode").apply {
                        toolTipText = "Enable to compare two query variants"
                        addActionListener { toggleAbTestMode() }
                    }
                    add(abTestCheckbox)
                }
                add(leftPanel, BorderLayout.WEST)

                val controlsPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 8, 0)).apply {
                    add(JBLabel("Runs:"))
                    runCountSpinner = JSpinner(SpinnerNumberModel(1, 1, 100, 1)).apply {
                        preferredSize = Dimension(60, 25)
                        toolTipText = "Number of times to run each query"
                    }
                    add(runCountSpinner)

                    add(JBLabel("Delay (ms):"))
                    delaySpinner = JSpinner(SpinnerNumberModel(0, 0, 10000, 100)).apply {
                        preferredSize = Dimension(80, 25)
                        toolTipText = "Delay between runs"
                    }
                    add(delaySpinner)

                    val runBothButton = JButton("Run Both").apply {
                        toolTipText = "Run both queries and compare (A/B test mode)"
                        addActionListener { runBothProfiles() }
                    }
                    add(runBothButton)
                }
                add(controlsPanel, BorderLayout.EAST)
                border = JBUI.Borders.emptyBottom(8)
            }
            add(headerPanel, BorderLayout.NORTH)

            // Query editors
            val editorsPanel = JPanel(BorderLayout())

            // Query A panel
            val queryAPanel = JPanel(BorderLayout()).apply {
                border = JBUI.Borders.empty(0, 0, 0, 4)

                val headerA = JPanel(BorderLayout()).apply {
                    add(JBLabel("Query A").apply {
                        font = font.deriveFont(Font.BOLD)
                        foreground = JBColor.BLUE
                    }, BorderLayout.WEST)
                    add(JButton("Run A").apply {
                        addActionListener { runProfileA() }
                    }, BorderLayout.EAST)
                    border = JBUI.Borders.emptyBottom(4)
                }
                add(headerA, BorderLayout.NORTH)

                queryEditorA = EditorTextField(queryText, project, com.intellij.openapi.fileTypes.PlainTextFileType.INSTANCE).apply {
                    setOneLineMode(false)
                }
                add(JBScrollPane(queryEditorA), BorderLayout.CENTER)
            }

            // Query B panel (initially hidden)
            queryBPanel = JPanel(BorderLayout()).apply {
                border = JBUI.Borders.empty(0, 4, 0, 0)

                val headerB = JPanel(BorderLayout()).apply {
                    add(JBLabel("Query B").apply {
                        font = font.deriveFont(Font.BOLD)
                        foreground = JBColor(Color(0, 128, 0), Color(100, 200, 100))
                    }, BorderLayout.WEST)
                    add(JButton("Run B").apply {
                        addActionListener { runProfileB() }
                    }, BorderLayout.EAST)
                    border = JBUI.Borders.emptyBottom(4)
                }
                add(headerB, BorderLayout.NORTH)

                queryEditorB = EditorTextField(queryText, project, com.intellij.openapi.fileTypes.PlainTextFileType.INSTANCE).apply {
                    setOneLineMode(false)
                }
                add(JBScrollPane(queryEditorB), BorderLayout.CENTER)
                isVisible = false
            }

            val querySplitPane = JSplitPane(JSplitPane.HORIZONTAL_SPLIT, queryAPanel, queryBPanel).apply {
                dividerLocation = 530
                resizeWeight = 0.5
            }
            editorsPanel.add(querySplitPane, BorderLayout.CENTER)
            add(editorsPanel, BorderLayout.CENTER)
        }

        // Bottom panel: comparison results + tabs
        val bottomPanel = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(8)

            // Comparison panel
            comparisonPanel = createComparisonPanel()
            add(comparisonPanel, BorderLayout.NORTH)

            // Tabbed pane
            tabbedPane = JBTabbedPane().apply {
                executionPlanTable = JBTable(DefaultTableModel()).apply {
                    autoResizeMode = JTable.AUTO_RESIZE_ALL_COLUMNS
                }
                addTab("Execution Plan", JBScrollPane(executionPlanTable))

                indexStatsTable = JBTable(DefaultTableModel()).apply {
                    autoResizeMode = JTable.AUTO_RESIZE_ALL_COLUMNS
                }
                addTab("Index Statistics", JBScrollPane(indexStatsTable))

                warningsArea = JBTextArea().apply {
                    isEditable = false
                    font = Font(Font.MONOSPACED, Font.PLAIN, 12)
                }
                addTab("Warnings", JBScrollPane(warningsArea))
            }
            add(tabbedPane, BorderLayout.CENTER)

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

    private fun toggleAbTestMode() {
        queryBPanel.isVisible = abTestCheckbox.isSelected
        contentPane.revalidate()
        contentPane.repaint()
    }

    private fun createComparisonPanel(): JPanel {
        return JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(0, 0, 12, 0)

            val titleLabel = JBLabel("Performance Comparison").apply {
                font = font.deriveFont(Font.BOLD, 14f)
                border = JBUI.Borders.emptyBottom(8)
            }
            add(titleLabel, BorderLayout.NORTH)

            val statsContainer = JPanel(GridLayout(1, 2, 16, 0)).apply {
                border = JBUI.Borders.customLine(JBColor.border(), 1)

                // Query A stats
                val statsAPanel = JPanel(BorderLayout()).apply {
                    border = JBUI.Borders.empty(8)
                    background = JBUI.CurrentTheme.ToolWindow.background()

                    add(JBLabel("Query A").apply {
                        font = font.deriveFont(Font.BOLD, 12f)
                        foreground = JBColor.BLUE
                        border = JBUI.Borders.emptyBottom(8)
                    }, BorderLayout.NORTH)

                    val gridA = JPanel(GridLayout(2, 4, 10, 4)).apply {
                        isOpaque = false
                        accessTypeLabelA = createStatLabel("Access", "—")
                        usedIndexesLabelA = createStatLabel("Indexes", "—")
                        executionTimeLabelA = createStatLabel("Avg", "—")
                        minTimeLabelA = createStatLabel("Min", "—")
                        maxTimeLabelA = createStatLabel("Max", "—")
                        rowsExaminedLabelA = createStatLabel("Examined", "—")
                        rowsReturnedLabelA = createStatLabel("Returned", "—")
                        filterEfficiencyLabelA = createStatLabel("Efficiency", "—")

                        add(accessTypeLabelA)
                        add(usedIndexesLabelA)
                        add(executionTimeLabelA)
                        add(minTimeLabelA)
                        add(maxTimeLabelA)
                        add(rowsExaminedLabelA)
                        add(rowsReturnedLabelA)
                        add(filterEfficiencyLabelA)
                    }
                    add(gridA, BorderLayout.CENTER)
                }
                add(statsAPanel)

                // Query B stats
                val statsBPanel = JPanel(BorderLayout()).apply {
                    border = JBUI.Borders.empty(8)
                    background = JBUI.CurrentTheme.ToolWindow.background()

                    add(JBLabel("Query B").apply {
                        font = font.deriveFont(Font.BOLD, 12f)
                        foreground = JBColor(Color(0, 128, 0), Color(100, 200, 100))
                        border = JBUI.Borders.emptyBottom(8)
                    }, BorderLayout.NORTH)

                    val gridB = JPanel(GridLayout(2, 4, 10, 4)).apply {
                        isOpaque = false
                        accessTypeLabelB = createStatLabel("Access", "—")
                        usedIndexesLabelB = createStatLabel("Indexes", "—")
                        executionTimeLabelB = createStatLabel("Avg", "—")
                        minTimeLabelB = createStatLabel("Min", "—")
                        maxTimeLabelB = createStatLabel("Max", "—")
                        rowsExaminedLabelB = createStatLabel("Examined", "—")
                        rowsReturnedLabelB = createStatLabel("Returned", "—")
                        filterEfficiencyLabelB = createStatLabel("Efficiency", "—")

                        add(accessTypeLabelB)
                        add(usedIndexesLabelB)
                        add(executionTimeLabelB)
                        add(minTimeLabelB)
                        add(maxTimeLabelB)
                        add(rowsExaminedLabelB)
                        add(rowsReturnedLabelB)
                        add(filterEfficiencyLabelB)
                    }
                    add(gridB, BorderLayout.CENTER)
                }
                add(statsBPanel)
            }
            add(statsContainer, BorderLayout.CENTER)
        }
    }

    private fun createStatLabel(title: String, value: String): JPanel {
        return JPanel(BorderLayout()).apply {
            isOpaque = false
            add(JBLabel(title).apply {
                foreground = JBColor.GRAY
                font = font.deriveFont(10f)
            }, BorderLayout.NORTH)
            add(JBLabel(value).apply {
                font = font.deriveFont(Font.BOLD, 12f)
            }, BorderLayout.CENTER)
        }
    }

    private fun updateStatLabel(panel: JPanel, value: String, color: Color = JBColor.foreground()) {
        val valueLbl = panel.components.filterIsInstance<JBLabel>().lastOrNull()
        valueLbl?.text = value
        valueLbl?.foreground = color
    }

    private fun runProfileA() {
        runSingleProfile(queryEditorA.text, "A",
            accessTypeLabelA, usedIndexesLabelA, executionTimeLabelA,
            minTimeLabelA, maxTimeLabelA, rowsExaminedLabelA,
            rowsReturnedLabelA, filterEfficiencyLabelA)
    }

    private fun runProfileB() {
        runSingleProfile(queryEditorB.text, "B",
            accessTypeLabelB, usedIndexesLabelB, executionTimeLabelB,
            minTimeLabelB, maxTimeLabelB, rowsExaminedLabelB,
            rowsReturnedLabelB, filterEfficiencyLabelB)
    }

    private fun runSingleProfile(
        sql: String,
        queryName: String,
        accessTypeLabel: JPanel,
        usedIndexesLabel: JPanel,
        executionTimeLabel: JPanel,
        minTimeLabel: JPanel,
        maxTimeLabel: JPanel,
        rowsExaminedLabel: JPanel,
        rowsReturnedLabel: JPanel,
        filterEfficiencyLabel: JPanel
    ) {
        val settings = QueryProfilerSettings.getInstance(project)
        if (!settings.isConfigured) {
            statusLabel.text = "⚠ Database not configured (Settings → Tools → AB-DB Query Profiler)"
            statusLabel.foreground = JBColor.ORANGE
            return
        }

        if (sql.isBlank()) {
            statusLabel.text = "⚠ Query $queryName is empty"
            statusLabel.foreground = JBColor.ORANGE
            return
        }

        val runCount = runCountSpinner.value as Int
        val delayMs = delaySpinner.value as Int

        statusLabel.text = "Running Query $queryName..."
        statusLabel.foreground = JBColor.foreground()

        ProgressManager.getInstance().run(object : Task.Backgroundable(project, "Profiling Query $queryName...", true) {
            override fun run(indicator: ProgressIndicator) {
                try {
                    val profile = QueryExecutor.profileMultipleRuns(project, settings, sql, runCount, delayMs, indicator)

                    ApplicationManager.getApplication().invokeLater {
                        showProfileStats(profile, accessTypeLabel, usedIndexesLabel, executionTimeLabel,
                            minTimeLabel, maxTimeLabel, rowsExaminedLabel, rowsReturnedLabel, filterEfficiencyLabel)

                        // Show execution plan and index stats for this query
                        showExecutionPlan(profile)
                        showIndexStats(profile)
                        showWarnings(profile, null)

                        statusLabel.text = "✓ Query $queryName profile complete"
                        statusLabel.foreground = JBColor.foreground()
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

    private fun runBothProfiles() {
        val settings = QueryProfilerSettings.getInstance(project)
        if (!settings.isConfigured) {
            statusLabel.text = "⚠ Database not configured (Settings → Tools → AB-DB Query Profiler)"
            statusLabel.foreground = JBColor.ORANGE
            return
        }

        val sqlA = queryEditorA.text
        val sqlB = if (abTestCheckbox.isSelected) queryEditorB.text else null

        if (sqlA.isBlank()) {
            statusLabel.text = "⚠ Query A is empty"
            statusLabel.foreground = JBColor.ORANGE
            return
        }

        if (sqlB != null && sqlB.isBlank()) {
            statusLabel.text = "⚠ Query B is empty"
            statusLabel.foreground = JBColor.ORANGE
            return
        }

        val runCount = runCountSpinner.value as Int
        val delayMs = delaySpinner.value as Int
        val isAbTest = abTestCheckbox.isSelected

        statusLabel.text = if (isAbTest) "Running A/B comparison..." else "Running profile..."
        statusLabel.foreground = JBColor.foreground()
        resetStats()

        ProgressManager.getInstance().run(object : Task.Backgroundable(project, "Profiling queries...", true) {
            override fun run(indicator: ProgressIndicator) {
                try {
                    // Run Query A
                    indicator.text = "Profiling Query A..."
                    indicator.fraction = 0.0
                    val profileA = QueryExecutor.profileMultipleRuns(project, settings, sqlA, runCount, delayMs, indicator)

                    // Run Query B if A/B test mode
                    val profileB = if (sqlB != null) {
                        indicator.text = "Profiling Query B..."
                        indicator.fraction = 0.5
                        QueryExecutor.profileMultipleRuns(project, settings, sqlB, runCount, delayMs, indicator)
                    } else null

                    ApplicationManager.getApplication().invokeLater {
                        showComparisonResults(profileA, profileB)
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
        // Reset Query A stats
        updateStatLabel(accessTypeLabelA, "—")
        updateStatLabel(usedIndexesLabelA, "—")
        updateStatLabel(executionTimeLabelA, "—")
        updateStatLabel(minTimeLabelA, "—")
        updateStatLabel(maxTimeLabelA, "—")
        updateStatLabel(rowsExaminedLabelA, "—")
        updateStatLabel(rowsReturnedLabelA, "—")
        updateStatLabel(filterEfficiencyLabelA, "—")

        // Reset Query B stats
        updateStatLabel(accessTypeLabelB, "—")
        updateStatLabel(usedIndexesLabelB, "—")
        updateStatLabel(executionTimeLabelB, "—")
        updateStatLabel(minTimeLabelB, "—")
        updateStatLabel(maxTimeLabelB, "—")
        updateStatLabel(rowsExaminedLabelB, "—")
        updateStatLabel(rowsReturnedLabelB, "—")
        updateStatLabel(filterEfficiencyLabelB, "—")

        warningsArea.text = ""
    }

    private fun showComparisonResults(profileA: QueryProfile, profileB: QueryProfile?) {
        // Show Query A results
        showProfileStats(profileA,
            accessTypeLabelA, usedIndexesLabelA, executionTimeLabelA,
            minTimeLabelA, maxTimeLabelA, rowsExaminedLabelA,
            rowsReturnedLabelA, filterEfficiencyLabelA)

        // Show Query B results if available
        if (profileB != null) {
            showProfileStats(profileB,
                accessTypeLabelB, usedIndexesLabelB, executionTimeLabelB,
                minTimeLabelB, maxTimeLabelB, rowsExaminedLabelB,
                rowsReturnedLabelB, filterEfficiencyLabelB)

            // Highlight winner
            highlightWinner(profileA, profileB)
        }

        // Show execution plan for Query A (or both in future enhancement)
        showExecutionPlan(profileA)
        showIndexStats(profileA)
        showWarnings(profileA, profileB)

        // Status
        if (profileB != null) {
            val winner = if (profileA.executionTimeMs < profileB.executionTimeMs) "Query A" else "Query B"
            val diff = kotlin.math.abs(profileA.executionTimeMs - profileB.executionTimeMs)
            val pctDiff = if (maxOf(profileA.executionTimeMs, profileB.executionTimeMs) > 0) {
                (diff.toDouble() / maxOf(profileA.executionTimeMs, profileB.executionTimeMs) * 100).toInt()
            } else 0
            statusLabel.text = "✓ $winner is faster by ${diff}ms ($pctDiff%)"
            statusLabel.foreground = JBColor.foreground()
        } else {
            statusLabel.text = "✓ Profile complete"
            statusLabel.foreground = JBColor.foreground()
        }
    }

    private fun showProfileStats(
        profile: QueryProfile,
        accessTypeLabel: JPanel,
        usedIndexesLabel: JPanel,
        executionTimeLabel: JPanel,
        minTimeLabel: JPanel,
        maxTimeLabel: JPanel,
        rowsExaminedLabel: JPanel,
        rowsReturnedLabel: JPanel,
        filterEfficiencyLabel: JPanel
    ) {
        val eff = profile.indexEffectiveness

        val accessColor = when {
            eff.isFullTableScan -> JBColor.RED
            eff.accessType in listOf("ALL", "SEQ SCAN", "TABLE SCAN") -> JBColor.RED
            eff.accessType in listOf("INDEX", "INDEX SCAN", "RANGE", "REF", "EQ_REF", "CONST") -> JBColor.GREEN
            else -> JBColor.ORANGE
        }
        updateStatLabel(accessTypeLabel, eff.accessType, accessColor)

        val indexText = if (eff.usedIndexes.isNotEmpty()) eff.usedIndexes.joinToString(", ") else "None"
        updateStatLabel(usedIndexesLabel, indexText, if (eff.usedIndexes.isEmpty()) JBColor.RED else JBColor.GREEN)

        val timeColor = when {
            profile.executionTimeMs > 1000 -> JBColor.RED
            profile.executionTimeMs > 100 -> JBColor.ORANGE
            else -> JBColor.foreground()
        }
        updateStatLabel(executionTimeLabel, "${profile.executionTimeMs}ms", timeColor)

        if (profile.runCount > 1) {
            updateStatLabel(minTimeLabel, "${profile.minExecutionTimeMs}ms")
            updateStatLabel(maxTimeLabel, "${profile.maxExecutionTimeMs}ms")
        } else {
            updateStatLabel(minTimeLabel, "—")
            updateStatLabel(maxTimeLabel, "—")
        }

        updateStatLabel(rowsExaminedLabel, eff.rowsExamined.toString())
        updateStatLabel(rowsReturnedLabel, eff.rowsReturned.toString())

        val effColor = when {
            eff.filterEfficiency < 10 -> JBColor.RED
            eff.filterEfficiency < 50 -> JBColor.ORANGE
            else -> JBColor.GREEN
        }
        updateStatLabel(filterEfficiencyLabel, String.format("%.1f%%", eff.filterEfficiency), effColor)
    }

    private fun highlightWinner(profileA: QueryProfile, profileB: QueryProfile) {
        val aWins = profileA.executionTimeMs < profileB.executionTimeMs

        // Highlight winner's time in green, loser's in red
        if (aWins) {
            updateStatLabel(executionTimeLabelA, "${profileA.executionTimeMs}ms", JBColor.GREEN)
            updateStatLabel(executionTimeLabelB, "${profileB.executionTimeMs}ms", JBColor.RED)
        } else {
            updateStatLabel(executionTimeLabelA, "${profileA.executionTimeMs}ms", JBColor.RED)
            updateStatLabel(executionTimeLabelB, "${profileB.executionTimeMs}ms", JBColor.GREEN)
        }
    }

    private fun showExecutionPlan(profile: QueryProfile) {
        if (profile.executionPlan.isNotEmpty()) {
            val columns = profile.executionPlan.first().keys.toTypedArray()
            val data = profile.executionPlan.map { row ->
                columns.map { col -> row[col] ?: "" }.toTypedArray()
            }.toTypedArray()
            executionPlanTable.model = DefaultTableModel(data, columns)
        } else {
            executionPlanTable.model = DefaultTableModel(arrayOf(arrayOf("No execution plan available")), arrayOf("Info"))
        }
    }

    private fun showIndexStats(profile: QueryProfile) {
        if (profile.indexStats.isNotEmpty()) {
            val indexColumns = arrayOf("TABLE", "INDEX", "COLUMN", "SEQ", "CARDINALITY", "ROWS", "SELECTIVITY", "STATUS")
            val redundantIndexes = findRedundantIndexes(profile.indexStats)

            val indexData = profile.indexStats.map { idx ->
                val status = when {
                    redundantIndexes.contains(idx.indexName) -> "⚠ Redundant"
                    idx.selectivity < 0.01 -> "Very low"
                    idx.selectivity < 0.1 -> "Low"
                    else -> "OK"
                }
                arrayOf(
                    idx.tableName, idx.indexName, idx.columnName,
                    idx.seqInIndex.toString(), idx.cardinality.toString(),
                    idx.totalRows.toString(), String.format("%.2f%%", idx.selectivity * 100), status
                )
            }.toTypedArray()

            indexStatsTable.model = DefaultTableModel(indexData, indexColumns)
            indexStatsTable.setDefaultRenderer(Any::class.java, IndexStatsRenderer(redundantIndexes, profile.indexStats))
        } else {
            indexStatsTable.model = DefaultTableModel(arrayOf(arrayOf("No index statistics available")), arrayOf("Info"))
        }
    }

    private fun showWarnings(profileA: QueryProfile, profileB: QueryProfile?) {
        val warnings = mutableListOf<String>()

        warnings.add("=== Query A Warnings ===")
        if (profileA.warnings.isNotEmpty()) {
            warnings.addAll(profileA.warnings)
        } else {
            warnings.add("✓ No warnings")
        }

        if (profileB != null) {
            warnings.add("")
            warnings.add("=== Query B Warnings ===")
            if (profileB.warnings.isNotEmpty()) {
                warnings.addAll(profileB.warnings)
            } else {
                warnings.add("✓ No warnings")
            }
        }

        warningsArea.text = warnings.joinToString("\n")
        val totalWarnings = profileA.warnings.size + (profileB?.warnings?.size ?: 0)
        tabbedPane.setTitleAt(2, if (totalWarnings > 0) "Warnings ($totalWarnings)" else "Warnings")
    }

    private fun findRedundantIndexes(indexStats: List<IndexInfo>): Set<String> {
        val redundant = mutableSetOf<String>()
        val byTable = indexStats.groupBy { it.tableName }

        for ((_, indexes) in byTable) {
            val byIndex = indexes.groupBy { it.indexName }
            val singleColumnIndexes = byIndex.filter { it.value.size == 1 }
            val compositeIndexes = byIndex.filter { it.value.size > 1 }

            for ((singleIndexName, singleIndexCols) in singleColumnIndexes) {
                val singleColumn = singleIndexCols.first().columnName
                for ((_, compositeCols) in compositeIndexes) {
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

    override fun createActions(): Array<Action> = arrayOf(okAction)
}

class IndexStatsRenderer(
    private val redundantIndexes: Set<String>,
    private val indexStats: List<IndexInfo>
) : DefaultTableCellRenderer() {

    private val selectivityMap = indexStats.associate {
        "${it.tableName}|${it.indexName}|${it.columnName}" to it.selectivity
    }

    override fun getTableCellRendererComponent(
        table: JTable, value: Any?, isSelected: Boolean, hasFocus: Boolean, row: Int, column: Int
    ): Component {
        val component = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column)

        if (!isSelected) {
            val indexName = table.getValueAt(row, 1)?.toString() ?: ""
            val columnHeader = table.model.getColumnName(column)

            component.background = if (redundantIndexes.contains(indexName)) Color(255, 255, 200) else Color.WHITE
            component.foreground = Color.BLACK

            if (columnHeader == "SELECTIVITY") {
                val tableName = table.getValueAt(row, 0)?.toString() ?: ""
                val colName = table.getValueAt(row, 2)?.toString() ?: ""
                val selectivity = selectivityMap["$tableName|$indexName|$colName"] ?: 0.0
                component.foreground = getSelectivityColor(selectivity)
                component.font = component.font.deriveFont(Font.BOLD)
            }

            if (columnHeader == "STATUS") {
                val status = value?.toString() ?: ""
                component.foreground = when {
                    status.contains("Redundant") -> Color(180, 100, 0)
                    status.contains("Very low") -> Color(139, 0, 0)
                    status.contains("Low") -> Color(220, 20, 60)
                    status == "OK" -> Color(0, 128, 0)
                    else -> Color.BLACK
                }
                if (status != "OK") component.font = component.font.deriveFont(Font.BOLD)
            }
        }
        return component
    }

    private fun getSelectivityColor(selectivity: Double) = when {
        selectivity < 0.01 -> Color(139, 0, 0)
        selectivity < 0.05 -> Color(220, 20, 60)
        selectivity < 0.10 -> Color(255, 107, 107)
        selectivity < 0.50 -> Color(255, 165, 0)
        else -> Color(34, 139, 34)
    }
}
