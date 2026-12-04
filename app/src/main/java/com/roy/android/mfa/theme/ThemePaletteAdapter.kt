package com.roy.android.mfa.theme

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.TooltipCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.roy.android.mfa.R
import com.roy.android.mfa.common.BaseListAdapter
import kotlin.math.roundToInt

internal class ThemePaletteAdapter(
  private var selected: MaterialSwatch,
  private val onSelect: (MaterialSwatch) -> Unit,
) : BaseListAdapter<ThemePaletteEntry, RecyclerView.ViewHolder>(DIFF_CALLBACK) {

  fun updateSelection(swatch: MaterialSwatch) {
    val previous = selected
    selected = swatch
    currentList.forEachIndexed { index, entry ->
      if (entry is ThemePaletteEntry.Shade && (entry.swatch == previous || entry.swatch == swatch)) {
        notifyItemChanged(index)
      }
    }
  }

  override fun getItemViewType(position: Int): Int =
    if (getItem(position) is ThemePaletteEntry.Heading) {
      TYPE_HEADING
    } else {
      TYPE_SWATCH
    }

  override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
    val inflater = LayoutInflater.from(parent.context)
    return if (TYPE_HEADING == viewType) {
      HeadingHolder(inflater.inflate(R.layout.item_theme_family, parent, false) as TextView)
    } else {
      SwatchHolder(inflater.inflate(R.layout.item_theme_swatch, parent, false))
    }
  }

  override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
    when (val entry = getItem(position)) {
      is ThemePaletteEntry.Heading -> (holder as HeadingHolder).bind(entry)
      is ThemePaletteEntry.Shade   -> (holder as SwatchHolder).bind(entry)
    }
  }

  private class HeadingHolder(private val title: TextView) : RecyclerView.ViewHolder(title) {
    init {
      ViewCompat.setAccessibilityHeading(title, true)
    }

    fun bind(entry: ThemePaletteEntry.Heading) {
      title.setText(entry.family.nameResource)
    }
  }

  private inner class SwatchHolder(view: View) : RecyclerView.ViewHolder(view) {
    private val circle = view.findViewById<ImageView>(R.id.swatch_circle) // Keeps the preview separate from the full-cell touch target.

    fun bind(entry: ThemePaletteEntry.Shade) {
      val swatch = entry.swatch
      val context = itemView.context
      val label = entry.label(context)
      val color = context.getColor(swatch.colorResource)
      val foreground = if (MIN_WHITE_CONTRAST <= ColorUtils.calculateContrast(Color.WHITE, color)) {
        Color.WHITE
      } else {
        Color.BLACK
      }
      val checked = swatch == selected
      val checkIcon = if (checked) {
        R.drawable.ic_palette_check
      } else {
        0
      }
      val strokeWidth = context.resources.displayMetrics.density.roundToInt().coerceAtLeast(1)
      val fill = GradientDrawable().apply {
        this.shape = GradientDrawable.OVAL
        setColor(color)
        setStroke(strokeWidth, ColorUtils.setAlphaComponent(foreground, 76))
      }
      circle.let {
        it.background = RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(foreground, 40)), fill, null)
        it.setImageResource(checkIcon)
        it.setColorFilter(foreground)
      }
      itemView.let {
        it.isSelected = checked
        it.contentDescription = label
        TooltipCompat.setTooltipText(it, label)
        it.setOnClickListener {
          onSelect(swatch)
        }
      }
    }
  }

  private companion object {
    const val MIN_WHITE_CONTRAST = 4.5
    const val TYPE_HEADING = 0
    const val TYPE_SWATCH = 1

    val DIFF_CALLBACK = object : DiffUtil.ItemCallback<ThemePaletteEntry>() {
      override fun areItemsTheSame(oldItem: ThemePaletteEntry, newItem: ThemePaletteEntry) = oldItem == newItem
      override fun areContentsTheSame(oldItem: ThemePaletteEntry, newItem: ThemePaletteEntry) = oldItem == newItem
    }
  }
}
