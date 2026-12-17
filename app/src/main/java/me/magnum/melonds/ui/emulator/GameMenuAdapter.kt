package me.magnum.melonds.ui.emulator

import android.content.Context
import me.magnum.melonds.R
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView

internal class GameMenuAdapter(context: Context, items: Array<String>, private val commands: List<PauseMenuOption>) :
    ArrayAdapter<String>(context, android.R.layout.simple_list_item_1, items) {
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = super.getView(position,convertView,parent) as TextView
        val dp = context.resources.displayMetrics.density
        val sessionStart = commands.size
        val icon = when {
            position == count-1 -> android.R.drawable.ic_menu_share
            position == count-2 -> android.R.drawable.ic_menu_preferences
            position >= sessionStart -> android.R.drawable.ic_menu_myplaces
            else -> when (commands[position].textResource) {
                R.string.settings -> R.drawable.ic_settings
                R.string.cheats -> R.drawable.ic_cheat
                R.string.save_state -> android.R.drawable.ic_menu_save
                R.string.load_state -> R.drawable.ic_folder
                R.string.reset -> R.drawable.ic_refresh
                R.string.rewind -> R.drawable.ic_clock
                R.string.achievements -> R.drawable.ic_trophy
                R.string.exit -> R.drawable.ic_clear
                else -> R.drawable.ic_menu
            }
        }
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon,0,0,0)
        row.compoundDrawablePadding = (16*dp).toInt()
        row.compoundDrawablesRelative[0]?.mutate()?.setTint(0xff365969.toInt())
        row.setBackgroundColor(if (position >= sessionStart) 0xffe5f3f6.toInt() else 0xfffafcfd.toInt())
        row.setTextColor(0xff132a35.toInt())
        row.textSize = 16f
        row.setSingleLine(false)
        row.layoutParams = android.widget.AbsListView.LayoutParams(-1,-2)
        row.minHeight = (54*dp).toInt()
        row.setPadding((18*dp).toInt(),(9*dp).toInt(),(16*dp).toInt(),(9*dp).toInt())
        return row
    }
}
