package app.halovyn.visualizer

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView

/**
 * Zona derulabilă cu butoanele de sub vizualizator. Își limitează singură înălțimea la fiecare
 * măsurare (rotire, ferestre multiple, pliabile, font mare, texte noi), ca vizualizatorul să nu
 * rămână o fâșie. Înainte limita se punea o singură dată, după ce interfața era așezată, iar pe
 * telefoanele lente pornirea o putea rata.
 */
class CapScroll : ScrollView {
    constructor(context: Context) : super(context)
    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)
    constructor(context: Context, attrs: AttributeSet?, style: Int) : super(context, attrs, style)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        var spec: Int = heightMeasureSpec
        val mode: Int = View.MeasureSpec.getMode(heightMeasureSpec)
        val size: Int = View.MeasureSpec.getSize(heightMeasureSpec)
        if (mode != View.MeasureSpec.UNSPECIFIED && size > 0 && waveShown()) {
            val minWave: Int = (120f * getResources().getDisplayMetrics().density).toInt()
            val cap: Int = PanelCap.height(size, minWave)
            if (cap in 1 until size) {
                spec = View.MeasureSpec.makeMeasureSpec(cap, View.MeasureSpec.AT_MOST)
            }
        }
        super.onMeasure(widthMeasureSpec, spec)
    }

    // În „imagine în imagine” vizualizatorul e ascuns, iar butoanele pot lua tot locul.
    private fun waveShown(): Boolean {
        val parent = getParent()
        if (parent !is ViewGroup) {
            return false
        }
        val wave: View? = parent.findViewById(R.id.wave_frame)
        return wave != null && wave.getVisibility() == View.VISIBLE
    }
}
