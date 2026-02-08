package com.abdb.plugin

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.EditorTextField
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Dimension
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
    private lateinit var resultPanel: JPanel

    init {
        title = "Query — $methodName"
        init()
    }

    override fun createCenterPanel(): JComponent {
        val root = JPanel(BorderLayout())
        root.preferredSize = Dimension(800, 500)

        val splitPane = JSplitPane(JSplitPane.HORIZONTAL_SPLIT).apply {
            dividerLocation = 400
            resizeWeight = 0.5
        }

        // Left panel: editable query + execute button
        val leftPanel = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(4)
            val label = JBLabel(if (isNative) "Native SQL" else "JPQL")
            label.border = JBUI.Borders.emptyBottom(4)
            add(label, BorderLayout.NORTH)

            queryEditor = EditorTextField(queryText, project, com.intellij.openapi.fileTypes.PlainTextFileType.INSTANCE).apply {
                setOneLineMode(false)
                preferredSize = Dimension(380, 420)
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

        // Right panel: results table
        resultPanel = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(4)
            resultLabel = JBLabel("Result")
            resultLabel.border = JBUI.Borders.emptyBottom(4)
            add(resultLabel, BorderLayout.NORTH)

            resultTable = JBTable(DefaultTableModel()).apply {
                autoResizeMode = JTable.AUTO_RESIZE_OFF
            }
            add(JBScrollPane(resultTable), BorderLayout.CENTER)
        }

        splitPane.leftComponent = leftPanel
        splitPane.rightComponent = resultPanel

        root.add(splitPane, BorderLayout.CENTER)
        return root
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

    private fun showResult(result: QueryResult) {
        resultLabel.text = "Result — ${result.rows.size} row(s)"
        val data = result.rows.map { it.toTypedArray<Any>() }.toTypedArray()
        val columns = result.columns.toTypedArray<Any>()
        val model = DefaultTableModel(data, columns)
        resultTable.model = model
    }

    override fun createActions(): Array<Action> {
        return arrayOf(okAction)
    }
}
