package com.erbws.respreviewdeveco.renderer

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.ide.ui.LafManager
import com.intellij.ide.ui.LafManagerListener
import com.intellij.openapi.project.ProjectManager

class ThemeChangeListener : LafManagerListener {
    override fun lookAndFeelChanged(source: LafManager) {
        IconPreviewCache.clear()
        MediaTooltipPreviewCache.clear()
        for (project in ProjectManager.getInstance().openProjects) {
            if (!project.isDisposed) {
                DaemonCodeAnalyzer.getInstance(project).settingsChanged()
            }
        }
    }
}
