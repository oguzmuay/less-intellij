package dev.less.iforge.ai

import com.intellij.ui.JBColor
import com.intellij.ui.RoundedLineBorder
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.panels.VerticalLayout
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.Rectangle
import javax.swing.BorderFactory
import javax.swing.Icon
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.Scrollable
import javax.swing.SwingConstants

/** Vertical list of conversation / fix-loop rows that wraps to the viewport width. */
class TimelinePanel : JPanel(VerticalLayout(JBUI.scale(10))), Scrollable {
    init {
        border = JBUI.Borders.empty(10, 12)
        isOpaque = false
    }

    override fun getPreferredScrollableViewportSize(): Dimension = preferredSize
    override fun getScrollableUnitIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) = JBUI.scale(16)
    override fun getScrollableBlockIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) = visibleRect.height
    override fun getScrollableTracksViewportWidth() = true
    override fun getScrollableTracksViewportHeight() = false

    /** Appends a row and scrolls it into view. */
    fun add(row: JComponent): JComponent {
        super.add(row)
        revalidate()
        repaint()
        row.scrollRectToVisible(Rectangle(0, 0, 1, row.height + JBUI.scale(40)))
        return row
    }
}

/** Builders for the rows of the AI panel timeline (mockups 02-04). */
object Rows {
    private val bubbleBackground = JBColor(Color(0xDCE6FA), Color(0x2E436E))
    private val issueBackground = JBColor(Color(0xFDECEC), Color(0x3B2626))
    private val issueForeground = JBColor(Color(0xC62828), Color(0xF28B82))
    private val cardBorder = JBColor.border()

    /** Wrapping, non-editable text. */
    fun text(value: String, font: java.awt.Font = JBFont.label(), color: Color = UIUtil.getLabelForeground()): JBTextArea =
        JBTextArea(value).apply {
            isEditable = false
            lineWrap = true
            wrapStyleWord = true
            isOpaque = false
            border = JBUI.Borders.empty()
            this.font = font
            foreground = color
        }

    /** The user's message, as a right-indented bubble. */
    fun user(message: String): JComponent = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = JBUI.Borders.emptyLeft(40)
        add(JPanel(BorderLayout()).apply {
            background = bubbleBackground
            border = BorderFactory.createCompoundBorder(RoundedLineBorder(bubbleBackground, JBUI.scale(8)), JBUI.Borders.empty(6, 10))
            add(text(message), BorderLayout.CENTER)
        })
    }

    /** A plain assistant / system message in a bordered card. */
    fun card(content: JComponent): JComponent = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = BorderFactory.createCompoundBorder(RoundedLineBorder(cardBorder, JBUI.scale(8)), JBUI.Borders.empty(8, 10))
        add(content, BorderLayout.CENTER)
    }

    /** Section caption, e.g. "FIX LOOP". */
    fun caption(value: String): JComponent = JBLabel(value.uppercase()).apply {
        font = JBFont.small()
        foreground = UIUtil.getContextHelpForeground()
    }

    /** Icon + bold title + optional grey subtitle; [Step.update] changes it in place. */
    class Step(icon: Icon, title: String, subtitle: String?) : JPanel(BorderLayout(JBUI.scale(8), 0)) {
        private val iconLabel = JBLabel(icon).apply { verticalAlignment = SwingConstants.TOP }
        private val titleLabel = text(title, JBFont.label().asBold())
        private val subtitleLabel = text(subtitle.orEmpty(), JBFont.small(), UIUtil.getContextHelpForeground())
        private val body = JPanel(VerticalLayout(JBUI.scale(2))).apply { isOpaque = false }

        init {
            isOpaque = false
            body.add(titleLabel)
            body.add(subtitleLabel)
            subtitleLabel.isVisible = subtitle != null
            add(iconLabel, BorderLayout.WEST)
            add(body, BorderLayout.CENTER)
        }

        /** True once [update] was called (the step got its outcome). */
        var done = false
            private set

        /** Replaces icon, title and subtitle. */
        fun update(icon: Icon, title: String, subtitle: String?) {
            done = true
            iconLabel.icon = icon
            titleLabel.text = title
            subtitleLabel.text = subtitle.orEmpty()
            subtitleLabel.isVisible = subtitle != null
            revalidate()
            repaint()
        }

        /** Adds extra content under the subtitle (issue list, buttons). */
        fun addDetail(component: JComponent) {
            body.add(component)
            revalidate()
        }
    }

    /** Monospace issue lines in a red-tinted box. Example line: "L58 › job "x" needs unknown job "y"" */
    fun issues(lines: List<String>): JComponent = JPanel(VerticalLayout(JBUI.scale(4))).apply {
        isOpaque = false
        lines.forEach { line ->
            add(JPanel(BorderLayout()).apply {
                background = issueBackground
                border = BorderFactory.createCompoundBorder(JBUI.Borders.customLineLeft(issueForeground), JBUI.Borders.empty(3, 8))
                add(text(line, JBFont.create(java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, JBFont.small().size)), issueForeground))
            })
        }
    }
}
