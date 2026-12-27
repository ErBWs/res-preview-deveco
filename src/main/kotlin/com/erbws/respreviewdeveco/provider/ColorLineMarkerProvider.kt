package com.erbws.respreviewdeveco.provider

import com.erbws.respreviewdeveco.matcher.ColorMatcher
import com.erbws.respreviewdeveco.matcher.ResourceReference
import com.erbws.respreviewdeveco.matcher.ResourceReferenceMatcher
import com.erbws.respreviewdeveco.matcher.ResourceScope
import com.erbws.respreviewdeveco.renderer.ColorIconRenderer
import com.erbws.respreviewdeveco.renderer.ColorSwatchIcon
import com.erbws.respreviewdeveco.resolver.AppColorResolution
import com.erbws.respreviewdeveco.resolver.AppColorResolver
import com.erbws.respreviewdeveco.utils.ColorPair
import com.erbws.respreviewdeveco.utils.ColorParser
import com.erbws.respreviewdeveco.resolver.SysColorResolver
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.ui.ColorChooserService
import com.intellij.ui.JBColor
import com.intellij.ui.awt.RelativePoint
import com.intellij.ui.picker.ColorListener
import com.intellij.ui.picker.ColorPickerPopupCloseListener
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Font
import java.awt.GridLayout
import java.awt.event.MouseEvent
import javax.swing.JButton
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.SwingConstants

class ColorLineMarkerProvider : AbstractResourceLineMarkerProvider() {
    override val matchers: List<ResourceReferenceMatcher> = listOf(ColorMatcher)

    override fun getName(): String = "HarmonyOS color preview"

    override fun createMarker(
        file: PsiFile,
        leaf: PsiElement,
        range: TextRange,
        ref: ResourceReference,
    ): LineMarkerInfo<PsiElement>? {
        val appResolution: AppColorResolution? = if (AppColorResolver.supports(ref)) {
            AppColorResolver.resolve(file.virtualFile, ref)
        } else {
            null
        }
        val pair: ColorPair = when (ref.scope) {
            ResourceScope.SYS -> SysColorResolver.getInstance().resolve(file.virtualFile, ref) ?: return null
            ResourceScope.APP, ResourceScope.HSP -> appResolution?.colors ?: return null
        }

        val icon = ColorIconRenderer.render(
            cacheKey = ref.displayKey,
            value = pair,
            isDark = !JBColor.isBright(),
            size = ColorIconRenderer.DEFAULT_GUTTER_SIZE,
        )
        val resourceKey = ref.displayKey

        return LineMarkerInfo(
            leaf,
            range,
            icon,
            null,
            { mouseEvent, _ -> showColorPopup(mouseEvent, leaf.project, ref, pair, appResolution) },
            GutterIconRenderer.Alignment.RIGHT,
        ) { resourceKey }
    }

    private fun showColorPopup(
        event: MouseEvent,
        project: Project,
        ref: ResourceReference,
        pair: ColorPair,
        appResolution: AppColorResolution?,
    ) {
        val anchor = RelativePoint(event)
        lateinit var popup: JBPopup

        val root = JPanel(BorderLayout(0, JBUI.scale(10))).apply {
            border = JBUI.Borders.empty(12, 14)
            background = JBColor.PanelBackground
        }

        val header = JLabel(ref.displayKey, SwingConstants.CENTER).apply {
            font = font.deriveFont(Font.BOLD)
        }
        root.add(header, BorderLayout.NORTH)

        val grid = JPanel(GridLayout(1, 2, JBUI.scale(16), 0)).apply {
            isOpaque = false
        }
        grid.add(
            buildVariantColumn(
                label = "Base",
                color = pair.base,
                editable = appResolution != null,
                actionLabel = if (pair.base != null) "Edit Base" else "Add Base",
            ) {
                popup.cancel()
                val res = appResolution ?: return@buildVariantColumn
                openColorPickerPopup(
                    project = project,
                    anchor = anchor,
                    initial = pair.base ?: Color.WHITE,
                ) { picked ->
                    AppColorResolver.updateColor(project, res.resourcesDir, isDark = false, ref.name, picked)
                }
            },
        )
        grid.add(
            buildVariantColumn(
                label = "Dark",
                color = pair.dark,
                editable = appResolution != null,
                actionLabel = if (pair.dark != null) "Edit Dark" else "Add Dark",
            ) {
                popup.cancel()
                val res = appResolution ?: return@buildVariantColumn
                openColorPickerPopup(
                    project = project,
                    anchor = anchor,
                    initial = pair.dark ?: pair.base ?: Color.BLACK,
                ) { picked ->
                    AppColorResolver.updateColor(project, res.resourcesDir, isDark = true, ref.name, picked)
                }
            },
        )
        root.add(grid, BorderLayout.CENTER)

        popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(root, null)
            .setMovable(false)
            .setResizable(false)
            .setRequestFocus(true)
            .createPopup()
        popup.show(anchor)
    }

    /**
     * Opens JetBrains' lightweight anchored "Choose color" popup (eyedropper, hue, alpha %, RGB/Hex)
     * and persists the final color when the popup closes.
     */
    private fun openColorPickerPopup(
        project: Project,
        anchor: RelativePoint,
        initial: Color,
        onApply: (Color) -> Unit,
    ) {
        var latestColor = initial
        var changed = false
        ColorChooserService.getInstance().showPopup(
            project,
            initial,
            ColorListener { color, _ ->
                latestColor = color
                changed = true
            },
            anchor,
            /* showAlpha = */ true,
            /* showAlphaAsPercent = */ true,
            object : ColorPickerPopupCloseListener {
                override fun onPopupClosed() {
                    if (changed && latestColor != initial) {
                        onApply(latestColor)
                    }
                }
            },
        )
    }

    private fun buildVariantColumn(
        label: String,
        color: Color?,
        editable: Boolean,
        actionLabel: String,
        onEdit: () -> Unit,
    ): JPanel {
        return JPanel(BorderLayout(0, JBUI.scale(6))).apply {
            isOpaque = false

            val title = JLabel(label, SwingConstants.CENTER).apply {
                foreground = JBColor.GRAY
            }
            add(title, BorderLayout.NORTH)

            val center = JPanel(BorderLayout(0, JBUI.scale(4))).apply {
                isOpaque = false
                if (color != null) {
                    add(JLabel(ColorSwatchIcon(color, null, size = POPUP_SWATCH_SIZE), SwingConstants.CENTER), BorderLayout.CENTER)
                    add(JLabel(ColorParser.formatDisplayHex(color), SwingConstants.CENTER).apply {
                        font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scale(11))
                    }, BorderLayout.SOUTH)
                } else {
                    add(JLabel("—", SwingConstants.CENTER).apply {
                        foreground = JBColor.GRAY
                        preferredSize = JBUI.size(POPUP_SWATCH_SIZE, POPUP_SWATCH_SIZE)
                    }, BorderLayout.CENTER)
                    add(JLabel("Not set", SwingConstants.CENTER).apply {
                        foreground = JBColor.GRAY
                        font = font.deriveFont(JBUI.scale(11).toFloat())
                    }, BorderLayout.SOUTH)
                }
            }
            add(center, BorderLayout.CENTER)

            if (editable) {
                val button = JButton(actionLabel).apply {
                    addActionListener { onEdit() }
                }
                add(button, BorderLayout.SOUTH)
            }
        }
    }

    companion object {
        private const val POPUP_SWATCH_SIZE = 40
    }
}
