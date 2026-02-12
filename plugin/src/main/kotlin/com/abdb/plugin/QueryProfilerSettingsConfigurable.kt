package com.abdb.plugin

import com.intellij.openapi.options.Configurable
import com.intellij.openapi.project.Project
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import java.sql.Driver
import java.util.Properties
import javax.swing.*

class QueryProfilerSettingsConfigurable(private val project: Project) : Configurable {

    private lateinit var urlField: JBTextField
    private lateinit var userField: JBTextField
    private lateinit var passwordField: JBPasswordField
    private lateinit var driverField: JBTextField
    private lateinit var statusLabel: JBLabel

    override fun getDisplayName(): String = "AB-DB Query Profiler"

    override fun createComponent(): JComponent {
        urlField = JBTextField()
        userField = JBTextField()
        passwordField = JBPasswordField()
        driverField = JBTextField()
        statusLabel = JBLabel(" ")

        val testButton = JButton("Test Connection").apply {
            addActionListener { testConnection() }
        }

        return FormBuilder.createFormBuilder()
            .addLabeledComponent("JDBC URL:", urlField)
            .addLabeledComponent("Username:", userField)
            .addLabeledComponent("Password:", passwordField)
            .addLabeledComponent("Driver class name:", driverField)
            .addComponent(JPanel().apply {
                layout = BoxLayout(this, BoxLayout.X_AXIS)
                add(testButton)
                add(Box.createHorizontalStrut(JBUI.scale(8)))
                add(statusLabel)
            })
            .addComponentFillVertically(JPanel(), 0)
            .panel
    }

    private fun testConnection() {
        val url = urlField.text.trim()
        val user = userField.text.trim()
        val password = String(passwordField.password)
        val driverClassName = driverField.text.trim()

        if (url.isBlank()) {
            statusLabel.text = "JDBC URL is required"
            return
        }

        if (driverClassName.isBlank()) {
            statusLabel.text = "Driver class name is required"
            return
        }

        try {
            // Load driver from plugin's bundled drivers
            val driverClass = Class.forName(driverClassName, true, this::class.java.classLoader)
            val driver = driverClass.getDeclaredConstructor().newInstance() as Driver

            val props = Properties().apply {
                if (user.isNotBlank()) setProperty("user", user)
                if (password.isNotBlank()) setProperty("password", password)
            }

            val conn = driver.connect(url, props)
            if (conn != null) {
                conn.use { c ->
                    // Just check if connection is valid, don't execute any statements
                    if (c.isValid(5)) {
                        val dbName = c.metaData.databaseProductName
                        val dbVersion = c.metaData.databaseProductVersion
                        statusLabel.text = "✓ Connected to $dbName $dbVersion"
                    } else {
                        statusLabel.text = "✓ Connection established"
                    }
                }
            } else {
                statusLabel.text = "Failed: Driver refused URL"
            }
        } catch (_: ClassNotFoundException) {
            statusLabel.text = "Failed: Driver class not found - $driverClassName"
        } catch (e: Exception) {
            statusLabel.text = "Failed: ${e.cause?.message ?: e.message}"
        }
    }

    override fun isModified(): Boolean {
        val settings = QueryProfilerSettings.getInstance(project)
        return urlField.text.trim() != settings.databaseUrl ||
            userField.text.trim() != settings.databaseUser ||
            String(passwordField.password) != settings.databasePassword ||
            driverField.text.trim() != settings.driverClassName
    }

    override fun apply() {
        val settings = QueryProfilerSettings.getInstance(project)
        settings.databaseUrl = urlField.text.trim()
        settings.databaseUser = userField.text.trim()
        settings.databasePassword = String(passwordField.password)
        settings.driverClassName = driverField.text.trim()
    }

    override fun reset() {
        val settings = QueryProfilerSettings.getInstance(project)
        urlField.text = settings.databaseUrl
        userField.text = settings.databaseUser
        passwordField.text = settings.databasePassword
        driverField.text = settings.driverClassName
    }
}
