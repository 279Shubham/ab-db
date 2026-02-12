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
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import javax.swing.*
import javax.swing.table.DefaultTableModel

class QueryPopupDialog(
    private val project: Project,
    private val queryText: String,
    private val isNative: Boolean,
    private val methodName: String
) : DialogWrapper(project, true) {

    private lateinit var queryEditor: EditorTextField
    private lateinit var resultTable: JBTable
    private lateinit var resultLabel: JBLabel
    private lateinit var profilePanel: JPanel
    private lateinit var executionTimeLabel: JBLabel
    private lateinit var connectionTimeLabel: JBLabel
    private lateinit var rowCountLabel: JBLabel
    private lateinit var queryTypeLabel: JBLabel

    init {
        title = "Query — $methodName"
        init()
    }

    override fun createCenterPanel(): JComponent {
        val root = JPanel(BorderLayout())
        root.preferredSize = Dimension(900, 550)

        val splitPane = JSplitPane(JSplitPane.HORIZONTAL_SPLIT).apply {
            dividerLocation = 400
            resizeWeight = 0.45
        }

        // Left panel: editable query + execute button
        val leftPanel = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(4)
            val label = JBLabel(if (isNative) "Native SQL" else "JPQL")
            label.border = JBUI.Borders.emptyBottom(4)
            add(label, BorderLayout.NORTH)

            queryEditor = EditorTextField(queryText, project, com.intellij.openapi.fileTypes.PlainTextFileType.INSTANCE).apply {
                setOneLineMode(false)
                preferredSize = Dimension(380, 400)
            }
            add(JBScrollPane(queryEditor), BorderLayout.CENTER)

            val executeButton = JButton("Execute").apply {
                addActionListener { executeQuery() }
            }
            val buttonPanel = JPanel(BorderLayout()).apply {
                border = JBUI.Borders.emptyTop(4)
                add(executeButton, BorderLayout.WEST)
            }
            add(buttonPanel, BorderLayout.SOUTH)
        }

        // Right panel: profiling stats + results table
        val rightPanel = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(4)

            // Profile stats panel at top
            profilePanel = createProfilePanel()
            add(profilePanel, BorderLayout.NORTH)

            // Results panel
            val resultsPanel = JPanel(BorderLayout()).apply {
                resultLabel = JBLabel("Result")
                resultLabel.border = JBUI.Borders.empty(4, 0)
                add(resultLabel, BorderLayout.NORTH)

                resultTable = JBTable(DefaultTableModel()).apply {
                    autoResizeMode = JTable.AUTO_RESIZE_OFF
                }
                add(JBScrollPane(resultTable), BorderLayout.CENTER)
            }
            add(resultsPanel, BorderLayout.CENTER)
        }

        splitPane.leftComponent = leftPanel
        splitPane.rightComponent = rightPanel

        root.add(splitPane, BorderLayout.CENTER)
        return root
    }

    private fun createProfilePanel(): JPanel {
        return JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(0, 0, 8, 0)

            val titleLabel = JBLabel("Profile Data").apply {
                font = font.deriveFont(Font.BOLD)
                border = JBUI.Borders.emptyBottom(4)
            }
            add(titleLabel, BorderLayout.NORTH)

            val statsPanel = JPanel(FlowLayout(FlowLayout.LEFT, 16, 4)).apply {
                border = JBUI.Borders.customLine(JBColor.border(), 1)
                background = JBUI.CurrentTheme.ToolWindow.background()

                queryTypeLabel = JBLabel("Type: —")
                executionTimeLabel = JBLabel("Execution: —")
                connectionTimeLabel = JBLabel("Connection: —")
                rowCountLabel = JBLabel("Rows: —")

                add(queryTypeLabel)
                add(executionTimeLabel)
                add(connectionTimeLabel)
                add(rowCountLabel)
            }
            add(statsPanel, BorderLayout.CENTER)
        }
    }

    private fun executeQuery() {
        val settings = QueryProfilerSettings.getInstance(project)
        if (!settings.isConfigured) {
            resultLabel.text = "Result — DB not configured (Settings → Tools → AB-DB Query Profiler)"
            return
        }

        val sql = queryEditor.text
        if (sql.isBlank()) {
            resultLabel.text = "Result — query is empty"
            return
        }

        resultLabel.text = "Result — executing..."
        resetProfileData()

        ProgressManager.getInstance().run(object : Task.Backgroundable(project, "Executing query...", false) {
            override fun run(indicator: ProgressIndicator) {
                try {
                    val result = QueryExecutor.execute(project, settings, sql)
                    ApplicationManager.getApplication().invokeLater {
                        showResult(result)
                    }
                } catch (e: Exception) {
                    ApplicationManager.getApplication().invokeLater {
                        resultLabel.text = "Result — Error"
                        resetProfileData()
                        val model = DefaultTableModel(
                            arrayOf(arrayOf<Any>(e.message ?: e.toString())),
                            arrayOf<Any>("Error")
                        )
                        resultTable.model = model
                    }
                }
            }
        })
    }

    private fun resetProfileData() {
        queryTypeLabel.text = "Type: —"
        executionTimeLabel.text = "Execution: —"
        connectionTimeLabel.text = "Connection: —"
        rowCountLabel.text = "Rows: —"
    }

    private fun showResult(result: QueryResult) {
        resultLabel.text = "Result — ${result.rows.size} row(s)"

        // Update profile data
        result.profileData?.let { profile ->
            queryTypeLabel.text = "Type: ${profile.queryType}"
            executionTimeLabel.text = "Execution: ${profile.executionTimeMs} ms"
            connectionTimeLabel.text = "Connection: ${profile.connectionTimeMs} ms"
            rowCountLabel.text = "Rows: ${profile.rowCount}"

            // Highlight slow queries
            if (profile.executionTimeMs > 1000) {
                executionTimeLabel.foreground = JBColor.RED
            } else if (profile.executionTimeMs > 100) {
                executionTimeLabel.foreground = JBColor.ORANGE
            } else {
                executionTimeLabel.foreground = JBColor.foreground()
            }
        }

        val data = result.rows.map { it.toTypedArray<Any>() }.toTypedArray()
        val columns = result.columns.toTypedArray<Any>()
        val model = DefaultTableModel(data, columns)
        resultTable.model = model
    }

    override fun createActions(): Array<Action> {
        return arrayOf(okAction)
    }
}
