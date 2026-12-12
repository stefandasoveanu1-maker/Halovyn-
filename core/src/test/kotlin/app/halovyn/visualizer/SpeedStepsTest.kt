package app.halovyn.visualizer

import java.util.Locale

object SpeedStepsTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        val steps = SpeedSteps.all()
        check(steps.size == 31, "31 de trepte (${steps.size})")
        check(steps[0] == 0.5f && steps[steps.size - 1] == 2f, "de la 0,5× la 2×")
        for (i in 1 until steps.size) {
            check(steps[i] > steps[i - 1], "crescător la $i")
        }
        // Vitezele salvate de versiunile vechi se regăsesc exact.
        for (old in floatArrayOf(0.75f, 1f, 1.25f, 1.5f)) {
            check(steps[SpeedSteps.nearest(steps, old)] == old, "treapta veche $old")
        }
        // Valorile stricate devin 1×, cele din afara intervalului se opresc la margini.
        for (bad in floatArrayOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            check(SpeedSteps.safe(bad) == 1f, "valoare stricată $bad")
            check(steps[SpeedSteps.nearest(steps, bad)] == 1f, "treapta pentru $bad")
        }
        check(SpeedSteps.safe(0.1f) == 0.5f && SpeedSteps.safe(9f) == 2f, "margini")
        check(steps[SpeedSteps.nearest(steps, 1.07f)] == 1.05f, "cea mai apropiată treaptă")
        check(SpeedSteps.nearest(FloatArray(0), 1f) == 0, "listă goală")
        // Butoanele „−” / „+”: o treaptă, oprite la margini, fără selecție pleacă de la viteza salvată.
        val one = SpeedSteps.nearest(steps, 1f)
        check(steps[SpeedSteps.nudge(steps, one, 1f, 1)] == 1.05f, "+ de la 1×")
        check(steps[SpeedSteps.nudge(steps, one, 1f, -1)] == 0.95f, "− de la 1×")
        check(SpeedSteps.nudge(steps, 0, 1f, -1) == 0, "− la 0,5× rămâne")
        check(SpeedSteps.nudge(steps, steps.size - 1, 1f, 1) == steps.size - 1, "+ la 2× rămâne")
        check(steps[SpeedSteps.nudge(steps, -1, 1.25f, 1)] == 1.3f, "fără selecție, de la viteza salvată")
        check(steps[SpeedSteps.nudge(steps, 99, Float.NaN, -1)] == 0.95f, "viteză stricată și poziție greșită")
        check(SpeedSteps.nudge(FloatArray(0), 0, 1f, 1) == 0, "listă goală la apăsare")
        // Butonul de pe ecranul principal: 0,75× → 1× → 1,25× → 1,5× → 2× → 0,75×.
        check(SpeedSteps.cycle(1f) == 1.25f, "1× → 1,25×")
        check(SpeedSteps.cycle(1.25f) == 1.5f, "1,25× → 1,5×")
        check(SpeedSteps.cycle(1.5f) == 2f, "1,5× → 2×")
        check(SpeedSteps.cycle(2f) == 0.75f, "2× → 0,75×")
        check(SpeedSteps.cycle(0.75f) == 1f, "0,75× → 1×")
        check(SpeedSteps.cycle(0.5f) == 0.75f, "0,5× → 0,75×")
        check(SpeedSteps.cycle(1.1f) == 1.25f, "între trepte, la următoarea")
        check(SpeedSteps.cycle(1.95f) == 2f, "1,95× → 2×")
        check(SpeedSteps.cycle(Float.NaN) == 1.25f, "stricată, de la 1×")
        for (step in steps) {
            check(SpeedSteps.safe(SpeedSteps.cycle(step)) == SpeedSteps.cycle(step), "în interval de la $step")
        }
        // Etichete în limba aleasă.
        check(SpeedSteps.label(1f, Locale.forLanguageTag("ro")) == "1×", "1× în română")
        check(SpeedSteps.label(1.5f, Locale.forLanguageTag("ro")) == "1,5×", "1,5× în română")
        check(SpeedSteps.label(0.95f, Locale.forLanguageTag("ro")) == "0,95×", "0,95× în română")
        check(SpeedSteps.label(1.25f, Locale.US) == "1.25×", "1.25× în engleză")
        check(SpeedSteps.label(1.25f, null).endsWith("×"), "fără limbă")
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("trepte viteza ok")
    }
}
