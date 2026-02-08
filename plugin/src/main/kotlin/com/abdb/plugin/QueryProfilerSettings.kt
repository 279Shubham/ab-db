package com.abdb.plugin

import com.intellij.credentialStore.CredentialAttributes
import com.intellij.credentialStore.generateServiceName
import com.intellij.ide.passwordSafe.PasswordSafe
import com.intellij.openapi.components.*
import com.intellij.openapi.project.Project

@Service(Service.Level.PROJECT)
@State(name = "QueryProfilerSettings", storages = [Storage(StoragePathMacros.WORKSPACE_FILE)])
class QueryProfilerSettings : SimplePersistentStateComponent<QueryProfilerSettings.State>(State()) {

    class State : BaseState() {
        var databaseUrl by string("")
        var databaseUser by string("")
        var driverClassName by string("")
    }

    var databaseUrl: String
        get() = state.databaseUrl ?: ""
        set(value) { state.databaseUrl = value }

    var databaseUser: String
        get() = state.databaseUser ?: ""
        set(value) { state.databaseUser = value }

    var driverClassName: String
        get() = state.driverClassName ?: ""
        set(value) { state.driverClassName = value }

    var databasePassword: String
        get() {
            val attrs = credentialAttributes()
            return PasswordSafe.instance.getPassword(attrs) ?: ""
        }
        set(value) {
            val attrs = credentialAttributes()
            PasswordSafe.instance.setPassword(attrs, value)
        }

    val isConfigured: Boolean
        get() = databaseUrl.isNotBlank()

    private fun credentialAttributes(): CredentialAttributes {
        return CredentialAttributes(generateServiceName("AB-DB", "QueryProfiler"))
    }

    companion object {
        fun getInstance(project: Project): QueryProfilerSettings {
            return project.getService(QueryProfilerSettings::class.java)
        }
    }
}
