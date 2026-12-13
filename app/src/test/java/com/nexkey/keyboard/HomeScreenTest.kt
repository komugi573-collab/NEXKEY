package com.nexkey.keyboard

import android.view.View
import android.view.ViewGroup
import com.nexkey.keyboard.ui.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Запускает главный экран в эмуляторе Android на JVM и печатает дерево видов: помогает искать «пустой экран». */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeScreenTest {
    private fun dump(v: View, depth: Int, out: StringBuilder) {
        out.append("  ".repeat(depth)).append(v.javaClass.simpleName)
            .append(' ').append(v.width).append('x').append(v.height)
            .append(" vis=").append(v.visibility).append(" alpha=").append(v.alpha).append('\n')
        if (v is ViewGroup && depth < 6) for (i in 0 until v.childCount) dump(v.getChildAt(i), depth + 1, out)
    }

    private fun findScroll(v: View): android.widget.ScrollView? {
        if (v is android.widget.ScrollView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findScroll(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun check(label: String, activity: MainActivity) {
        val decor = activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, 1080, 2200)
        val out = StringBuilder("=== $label ===\n")
        dump(decor, 0, out)
        println(out)
        val content = activity.findViewById<ViewGroup>(android.R.id.content)
        assertTrue("$label: пустой content\n$out", content.childCount > 0 && content.getChildAt(0).height > 0)
        val scroll = findScroll(content)
        assertTrue("$label: прокручиваемая область имеет нулевую высоту\n$out", scroll != null && scroll.height > 500)
    }

    @Test fun homeScreenIsLaidOut() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().visible()
        check("после запуска", controller.get())
        controller.pause().resume()
        check("после возврата", controller.get())
    }
}
