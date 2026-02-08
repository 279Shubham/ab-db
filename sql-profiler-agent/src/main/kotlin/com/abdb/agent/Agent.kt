package com.abdb.agent

import net.bytebuddy.agent.builder.AgentBuilder
import net.bytebuddy.implementation.MethodDelegation
import net.bytebuddy.implementation.bind.annotation.Argument
import net.bytebuddy.implementation.bind.annotation.RuntimeType
import net.bytebuddy.implementation.bind.annotation.SuperCall
import net.bytebuddy.description.method.MethodDescription
import net.bytebuddy.description.type.TypeDescription
import net.bytebuddy.matcher.ElementMatchers.*
import java.lang.instrument.Instrumentation
import java.sql.DriverManager
import java.util.concurrent.Callable
import com.p6spy.engine.common.PreparedStatementInformation
import com.p6spy.engine.event.JdbcEventListener
import java.sql.SQLException

class MyDbAgent {
    companion object {
        @JvmStatic
        fun premain(agentArgs: String?, inst: Instrumentation) {
            println("[Agent] Loaded. Intercepting JDBC connections...")

            AgentBuilder.Default()
                .type(named<TypeDescription>("java.sql.DriverManager"))
                .transform { builder, _, _, _, _ ->
                    builder.method(named<MethodDescription>("getConnection").and(takesArgument(0, String::class.java)))
                        .intercept(MethodDelegation.to(ConnectionInterceptor::class.java))
                }.installOn(inst)
        }
    }
}


object ConnectionInterceptor {
    @JvmStatic
    @RuntimeType
    fun intercept(@Argument(0) url: String, @SuperCall zuper: Callable<*>): Any? {
        if (url.startsWith("jdbc:") && !url.contains(":p6spy:")) {
            val newUrl = url.replace("jdbc:", "jdbc:p6spy:")
            println("[Agent] Redirecting $url to $newUrl")
            return DriverManager.getConnection(newUrl)
        }
        return zuper.call()
    }
}



class PerformanceMetricsListener : JdbcEventListener() {
    override fun onAfterExecuteQuery(statementInformation: PreparedStatementInformation, elapsed: Long, e: SQLException?) {
        val sql = statementInformation.sqlWithValues

        println("--- DB Performance Metric ---")
        println("Query: $sql")
        println("Execution Time: ${elapsed}ms")

        // TODO: Run EXPLAIN for the execution plan
        // getExecutionPlan(statementInformation)
    }
}
