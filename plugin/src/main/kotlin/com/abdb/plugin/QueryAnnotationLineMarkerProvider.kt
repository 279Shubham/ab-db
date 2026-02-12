package com.abdb.plugin

import com.intellij.codeInsight.daemon.GutterIconNavigationHandler
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProvider
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.util.IconLoader
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiIdentifier
import com.intellij.psi.PsiMethod
import com.intellij.psi.util.InheritanceUtil
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtClassOrObject

class QueryAnnotationLineMarkerProvider : LineMarkerProvider {

    companion object {
        private const val QUERY_ANNOTATION_FQ = "org.springframework.data.jpa.repository.Query"
        private const val QUERY_ANNOTATION_SHORT = "Query"
        private const val REPOSITORY_ANNOTATION = "org.springframework.stereotype.Repository"
        private const val REPOSITORY_INTERFACE = "org.springframework.data.repository.Repository"

        private val REPO_SIMPLE_NAMES = setOf(
            "Repository", "CrudRepository", "JpaRepository",
            "PagingAndSortingRepository", "ListCrudRepository",
            "ListPagingAndSortingRepository", "ReactiveCrudRepository"
        )
    }

    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? {
        // Java path
        if (element is PsiIdentifier) {
            val method = element.parent as? PsiMethod ?: return null
            if (method.nameIdentifier != element) return null
            return processJavaMethod(element, method)
        }

        // Kotlin path
        if (element.parent is KtNamedFunction) {
            val ktFunction = element.parent as KtNamedFunction
            if (ktFunction.nameIdentifier != element) return null
            return processKotlinFunction(element, ktFunction)
        }

        return null
    }

    private fun processJavaMethod(anchor: PsiElement, method: PsiMethod): LineMarkerInfo<*>? {
        val containingClass = method.containingClass ?: return null
        if (!containingClass.hasAnnotation(REPOSITORY_ANNOTATION) &&
            !InheritanceUtil.isInheritor(containingClass, false, REPOSITORY_INTERFACE)) return null

        val queryAnnotation = method.getAnnotation(QUERY_ANNOTATION_FQ) ?: return null
        val isNative = queryAnnotation.findAttributeValue("nativeQuery")?.text == "true"

        val queryText = queryAnnotation.findAttributeValue("value")?.text
            ?.removeSurrounding("\"") ?: ""

        return createMarker(anchor, isNative, queryText, method.name)
    }

    private fun processKotlinFunction(anchor: PsiElement, ktFunction: KtNamedFunction): LineMarkerInfo<*>? {
        val containingClass = ktFunction.parent?.parent as? KtClassOrObject ?: return null

        val superNames = containingClass.superTypeListEntries.map { it.text }
        val classAnnotations = containingClass.annotationEntries.map { it.shortName?.asString() }

        val isRepo = classAnnotations.contains("Repository") ||
            superNames.any { superName -> REPO_SIMPLE_NAMES.any { superName.contains(it) } }
        if (!isRepo) return null

        val queryEntry = ktFunction.annotationEntries.find { it.shortName?.asString() == QUERY_ANNOTATION_SHORT }
            ?: return null

        val isNative = queryEntry.valueArguments.any { arg ->
            arg.getArgumentName()?.asName?.asString() == "nativeQuery" &&
            arg.getArgumentExpression()?.text == "true"
        }

        // Extract query text from the first positional argument or "value" named argument
        val queryText = queryEntry.valueArguments
            .firstOrNull { arg ->
                val name = arg.getArgumentName()?.asName?.asString()
                name == null || name == "value"
            }
            ?.getArgumentExpression()?.text
            ?.removeSurrounding("\"")
            ?.removeSurrounding("\"\"\"") // Kotlin raw strings
            ?.trim()
            ?: ""

        return createMarker(anchor, isNative, queryText, ktFunction.name ?: "unknown")
    }

    private fun createMarker(
        anchor: PsiElement,
        isNative: Boolean,
        queryText: String,
        methodName: String
    ): LineMarkerInfo<*> {
        val tooltip = if (isNative) "Native SQL query" else "JPQL query"
        val navHandler = GutterIconNavigationHandler<PsiElement> { _, _ ->
            val project = anchor.project
            QueryPopupDialog(project, queryText, isNative, methodName).show()
        }
        val sqlIcon = IconLoader.getIcon("/icons/sql-query.svg", javaClass)
        return LineMarkerInfo(
            anchor,
            anchor.textRange,
            sqlIcon,
            { tooltip },
            navHandler,
            GutterIconRenderer.Alignment.CENTER,
            { tooltip }
        )
    }
}
