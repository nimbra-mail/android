package com.riangle.nimbra.model

import com.riangle.nimbra.core.BackupReview
import com.riangle.nimbra.core.DeletedTemplate
import com.riangle.nimbra.core.MailTemplate
import com.riangle.nimbra.core.TemplateException
import com.riangle.nimbra.engine.MailEngine

/** [FakeEngine] with templates, named, placed and refused as the engine's `templates.rs` does. */
class TemplatesEngine(val base: FakeEngine, templates: List<MailTemplate>, most: Int = MOST_TEMPLATES) : MailEngine by base {
    val calls = mutableListOf<String>()
    var keeper = SampleTemplates(templates, most)
    /** The templates a backup brings. */
    var inBackup: List<MailTemplate>? = null
    private var failing: TemplateException? = null
    /** Called once as they are read, after they were (a test acting meanwhile). */
    var onRead: (() -> Unit)? = null

    /** The next change is refused with [error]. */
    fun fail(error: TemplateException) {
        failing = error
    }

    private fun called(vararg call: String) {
        calls += call.joinToString(" | ")
        failing?.also { failing = null }?.let { throw it }
    }

    override fun templates(): List<MailTemplate> {
        val read = keeper.all()
        onRead?.also { onRead = null }?.invoke()
        return read
    }

    override fun templateNamed(name: String): MailTemplate? = keeper.named(name)

    override fun saveTemplate(name: String, untitled: String, subject: String, html: String): MailTemplate {
        called("save", name, subject, html)
        return keeper.save(name, untitled, subject, html)
    }

    override fun renameTemplate(templateId: String, name: String) {
        called("rename", templateId, name)
        keeper.rename(templateId, name)
    }

    override fun deleteTemplate(templateId: String): DeletedTemplate? {
        called("delete", templateId)
        return keeper.delete(templateId)
    }

    override fun restoreTemplate(deleted: DeletedTemplate) {
        called("restore", deleted.template.id)
        keeper.restore(deleted)
    }

    override fun importSettingsBackup(bytes: ByteArray): BackupReview {
        inBackup?.let { keeper = SampleTemplates(it) }
        return BackupReview(emptyList(), emptyList(), emptyList())
    }
}
