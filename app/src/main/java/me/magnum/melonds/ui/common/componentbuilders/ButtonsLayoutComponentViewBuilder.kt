package me.magnum.melonds.ui.common.componentbuilders

import android.content.Context
import android.view.View
import android.widget.ImageView
import me.magnum.melonds.R
import me.magnum.melonds.ui.common.LayoutComponentViewBuilder

class ButtonsLayoutComponentViewBuilder : LayoutComponentViewBuilder() {
    override fun build(context: Context): View {
        return GlassPad(context, me.magnum.melonds.domain.model.layout.LayoutComponent.BUTTONS)
    }

    override fun getAspectRatio() = 1f
}