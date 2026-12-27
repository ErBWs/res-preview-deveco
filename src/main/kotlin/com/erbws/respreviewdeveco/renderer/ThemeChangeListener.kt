package com.erbws.respreviewdeveco.renderer

import com.intellij.ide.ui.LafManager
import com.intellij.ide.ui.LafManagerListener

class ThemeChangeListener : LafManagerListener {
    override fun lookAndFeelChanged(source: LafManager) {
        IconPreviewCache.clear()
    }
}
