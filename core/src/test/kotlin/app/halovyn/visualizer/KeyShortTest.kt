package app.halovyn.visualizer

object KeyShortTest {
    @JvmStatic fun main(args: Array<String>) {
        val ctrl = KeyShort.META_CTRL_ON or 0x2000 // CTRL_ON + CTRL_LEFT_ON
        val shift = KeyShort.META_SHIFT_ON or 0x40 // SHIFT_ON + SHIFT_LEFT_ON
        val caps = 0x100000 // CAPS_LOCK_ON
        val num = 0x200000 // NUM_LOCK_ON

        check(KeyShort.action(KeyShort.SPACE, 0, 0) == KeyShort.TOGGLE, "spatiu = redare/pauza")
        check(KeyShort.action(KeyShort.SPACE, caps or num, 0) == KeyShort.TOGGLE, "caps/num lock nu conteaza")
        check(KeyShort.action(KeyShort.SPACE, 0, 1) == KeyShort.NONE, "spatiul tinut apasat nu comuta in bucla")
        check(KeyShort.action(KeyShort.SPACE, shift, 0) == KeyShort.NONE, "shift+spatiu ramane liber")
        check(KeyShort.action(KeyShort.SPACE, ctrl, 0) == KeyShort.NONE, "ctrl+spatiu (schimbarea limbii tastaturii) ramane liber")

        check(KeyShort.action(KeyShort.RIGHT, ctrl, 0) == KeyShort.NEXT, "ctrl+dreapta = urmatoarea")
        check(KeyShort.action(KeyShort.LEFT, ctrl, 0) == KeyShort.PREV, "ctrl+stanga = anterioara")
        check(KeyShort.action(KeyShort.RIGHT, ctrl, 3) == KeyShort.NONE, "ctrl+dreapta tinut nu sare peste zeci de piese")
        check(KeyShort.action(KeyShort.RIGHT, shift, 0) == KeyShort.FORWARD, "shift+dreapta = salt inainte")
        check(KeyShort.action(KeyShort.LEFT, shift, 5) == KeyShort.BACK, "shift+stanga tinut = salturi repetate")

        check(KeyShort.action(KeyShort.RIGHT, 0, 0) == KeyShort.NONE, "sageata simpla ramane pentru focus")
        check(KeyShort.action(KeyShort.LEFT, caps, 0) == KeyShort.NONE, "sageata simpla cu caps lock ramane pentru focus")
        check(KeyShort.action(KeyShort.RIGHT, ctrl or shift, 0) == KeyShort.NONE, "ctrl+shift ramane liber")
        check(KeyShort.action(KeyShort.RIGHT, KeyShort.META_ALT_ON, 0) == KeyShort.NONE, "alt+sageata ramane liber")
        check(KeyShort.action(KeyShort.RIGHT, KeyShort.META_META_ON, 0) == KeyShort.NONE, "meta+sageata ramane sistemului")
        check(KeyShort.action(66, 0, 0) == KeyShort.NONE, "enter nu e scurtatura")
        check(KeyShort.action(19, ctrl, 0) == KeyShort.NONE, "ctrl+sus nu e scurtatura")

        check(KeyShort.action(KeyShort.Z, ctrl, 0) == KeyShort.UNDO, "ctrl+z = anuleaza ordonarea")
        check(KeyShort.action(KeyShort.Z, ctrl, 2) == KeyShort.NONE, "ctrl+z tinut nu anuleaza in bucla")
        check(KeyShort.action(KeyShort.Z, 0, 0) == KeyShort.NONE, "z simplu ramane liber")
        check(KeyShort.action(KeyShort.Z, ctrl or shift, 0) == KeyShort.NONE, "ctrl+shift+z ramane liber")
        check(KeyShort.mirror(KeyShort.UNDO, true) == KeyShort.UNDO, "rtl nu schimba anularea")

        check(KeyShort.action(KeyShort.T, 0, 0) == KeyShort.SLEEP, "t = temporizatorul de oprire")
        check(KeyShort.action(KeyShort.T, caps, 0) == KeyShort.SLEEP, "t cu caps lock = temporizatorul")
        check(KeyShort.action(KeyShort.T, 0, 1) == KeyShort.NONE, "t tinut nu trece prin toate treptele")
        check(KeyShort.action(KeyShort.T, ctrl, 0) == KeyShort.NONE, "ctrl+t ramane liber")
        check(KeyShort.action(KeyShort.T, shift, 0) == KeyShort.NONE, "shift+t ramane liber")
        check(KeyShort.mirror(KeyShort.SLEEP, true) == KeyShort.SLEEP, "rtl nu schimba temporizatorul")
        check(KeyShort.action(KeyShort.M, 0, 0) == KeyShort.FAVORITE, "m = steluta piesei curente")
        check(KeyShort.action(KeyShort.M, caps, 0) == KeyShort.FAVORITE, "m cu caps lock = steluta")
        check(KeyShort.action(KeyShort.M, 0, 1) == KeyShort.NONE, "m tinut nu comuta steluta in bucla")
        check(KeyShort.action(KeyShort.M, ctrl, 0) == KeyShort.NONE, "ctrl+m ramane liber")
        check(KeyShort.action(KeyShort.M, shift, 0) == KeyShort.NEXT_FAVORITE, "shift+m = urmatoarea favorita")
        check(KeyShort.action(KeyShort.M, shift or caps, 0) == KeyShort.NEXT_FAVORITE, "shift+m cu caps lock = urmatoarea favorita")
        check(KeyShort.action(KeyShort.M, shift, 1) == KeyShort.NONE, "shift+m tinut nu sare prin toate favoritele")
        check(KeyShort.action(KeyShort.M, ctrl or shift, 0) == KeyShort.NONE, "ctrl+shift+m ramane liber")
        check(KeyShort.mirror(KeyShort.NEXT_FAVORITE, true) == KeyShort.NEXT_FAVORITE, "rtl nu schimba urmatoarea favorita")
        check(KeyShort.mirror(KeyShort.FAVORITE, true) == KeyShort.FAVORITE, "rtl nu schimba steluta")
        check(KeyShort.nextSleep(0) == 15, "oprit -> 15")
        check(KeyShort.nextSleep(15) == 30, "15 -> 30")
        check(KeyShort.nextSleep(30) == 60, "30 -> 60")
        check(KeyShort.nextSleep(60) == 0, "60 -> oprit")
        check(KeyShort.nextSleep(45) == 60, "45 din setari -> 60")
        check(KeyShort.nextSleep(90) == 0, "peste 60 -> oprit")

        check(KeyShort.action(KeyShort.LEFT_BRACKET, 0, 0) == KeyShort.SLOWER, "[ = mai incet")
        check(KeyShort.action(KeyShort.RIGHT_BRACKET, 0, 0) == KeyShort.FASTER, "] = mai repede")
        check(KeyShort.action(KeyShort.RIGHT_BRACKET, caps, 4) == KeyShort.FASTER, "] tinut apasat urca treptat")
        check(KeyShort.action(KeyShort.RIGHT_BRACKET, 0, 1) == KeyShort.NONE, "] tinut nu schimba viteza la fiecare repetare")
        check(KeyShort.action(KeyShort.LEFT_BRACKET, 0, 8) == KeyShort.SLOWER, "[ tinut coboara treptat")
        check(KeyShort.action(KeyShort.LEFT_BRACKET, shift, 0) == KeyShort.NONE, "shift+[ ramane liber")
        check(KeyShort.action(KeyShort.RIGHT_BRACKET, ctrl, 0) == KeyShort.NONE, "ctrl+] ramane liber")
        check(KeyShort.action(KeyShort.BACKSLASH, 0, 0) == KeyShort.NORMAL, "\\ = viteza normala")
        check(KeyShort.action(KeyShort.BACKSLASH, 0, 1) == KeyShort.NONE, "\\ tinut nu repeta")
        check(KeyShort.action(KeyShort.BACKSLASH, KeyShort.META_ALT_ON, 0) == KeyShort.NONE, "alt+\\ ramane liber")
        check(KeyShort.mirror(KeyShort.SLOWER, true) == KeyShort.SLOWER, "rtl nu schimba viteza")

        check(KeyShort.mirror(KeyShort.NEXT, true) == KeyShort.PREV, "rtl inverseaza piesele")
        check(KeyShort.mirror(KeyShort.FORWARD, true) == KeyShort.BACK, "rtl inverseaza saltul")
        check(KeyShort.mirror(KeyShort.TOGGLE, true) == KeyShort.TOGGLE, "rtl nu schimba spatiul")
        check(KeyShort.mirror(KeyShort.NEXT, false) == KeyShort.NEXT, "ltr neschimbat")

        check(KeyShort.action(KeyShort.SLASH, ctrl, 0) == KeyShort.HELP, "ctrl+/ = foaia scurtaturilor")
        check(KeyShort.action(KeyShort.SLASH, shift, 0) == KeyShort.HELP, "? = foaia scurtaturilor")
        check(KeyShort.action(KeyShort.SLASH, 0, 0) == KeyShort.NONE, "/ simplu ramane liber")
        check(KeyShort.action(KeyShort.SLASH, ctrl, 1) == KeyShort.NONE, "ctrl+/ tinut nu redeschide foaia")
        check(KeyShort.action(KeyShort.SLASH, KeyShort.META_META_ON, 0) == KeyShort.NONE, "meta+/ ramane sistemului")
        check(KeyShort.action(KeyShort.SLASH, ctrl or shift, 0) == KeyShort.NONE, "ctrl+shift+/ ramane liber")
        check(KeyShort.mirror(KeyShort.HELP, true) == KeyShort.HELP, "rtl nu schimba ajutorul")

        check(KeyShort.action(KeyShort.L, ctrl, 0) == KeyShort.LIST, "ctrl+l = deschide Lista")
        check(KeyShort.action(KeyShort.F, ctrl, 0) == KeyShort.FIND, "ctrl+f = cautarea din Lista")
        check(KeyShort.action(KeyShort.F, ctrl or caps, 0) == KeyShort.FIND, "ctrl+f cu caps lock = cautarea")
        check(KeyShort.action(KeyShort.L, ctrl, 1) == KeyShort.NONE, "ctrl+l tinut nu redeschide Lista")
        check(KeyShort.action(KeyShort.F, ctrl, 2) == KeyShort.NONE, "ctrl+f tinut nu repeta")
        check(KeyShort.action(KeyShort.L, 0, 0) == KeyShort.NONE, "l simplu ramane liber")
        check(KeyShort.action(KeyShort.F, 0, 0) == KeyShort.NONE, "f simplu ramane liber")
        check(KeyShort.action(KeyShort.F, ctrl or shift, 0) == KeyShort.NONE, "ctrl+shift+f ramane liber")
        check(KeyShort.action(KeyShort.L, KeyShort.META_META_ON, 0) == KeyShort.NONE, "meta+l ramane sistemului")
        check(KeyShort.action(KeyShort.F, KeyShort.META_ALT_ON, 0) == KeyShort.NONE, "alt+f ramane liber")
        check(KeyShort.mirror(KeyShort.LIST, true) == KeyShort.LIST, "rtl nu schimba Lista")
        check(KeyShort.mirror(KeyShort.FIND, true) == KeyShort.FIND, "rtl nu schimba cautarea")
        check(KeyShort.label(KeyShort.L, KeyShort.META_CTRL_ON, "x") == "\u2066Ctrl+L\u2069", "eticheta ctrl+l")
        check(KeyShort.label(KeyShort.F, KeyShort.META_CTRL_ON, "x") == "\u2066Ctrl+F\u2069", "eticheta ctrl+f")

        check(KeyShort.action(KeyShort.P, ctrl, 0) == KeyShort.PLAYLISTS, "ctrl+p = meniul Playlisturi")
        check(KeyShort.action(KeyShort.COMMA, ctrl, 0) == KeyShort.SETTINGS, "ctrl+, = Setari")
        check(KeyShort.action(KeyShort.P, ctrl or caps, 0) == KeyShort.PLAYLISTS, "ctrl+p cu caps lock")
        check(KeyShort.action(KeyShort.P, ctrl, 1) == KeyShort.NONE, "ctrl+p tinut nu redeschide meniul")
        check(KeyShort.action(KeyShort.COMMA, ctrl, 3) == KeyShort.NONE, "ctrl+, tinut nu repeta")
        check(KeyShort.action(KeyShort.P, 0, 0) == KeyShort.NONE, "p simplu ramane liber")
        check(KeyShort.action(KeyShort.COMMA, 0, 0) == KeyShort.NONE, ", simplu ramane liber")
        check(KeyShort.action(KeyShort.COMMA, shift, 0) == KeyShort.NONE, "shift+, ramane liber")
        check(KeyShort.action(KeyShort.P, ctrl or shift, 0) == KeyShort.NONE, "ctrl+shift+p ramane liber")
        check(KeyShort.action(KeyShort.P, KeyShort.META_META_ON, 0) == KeyShort.NONE, "meta+p ramane sistemului")
        check(KeyShort.action(KeyShort.COMMA, KeyShort.META_ALT_ON, 0) == KeyShort.NONE, "alt+, ramane liber")
        check(KeyShort.mirror(KeyShort.PLAYLISTS, true) == KeyShort.PLAYLISTS, "rtl nu schimba Playlisturi")
        check(KeyShort.mirror(KeyShort.SETTINGS, true) == KeyShort.SETTINGS, "rtl nu schimba Setari")
        check(KeyShort.label(KeyShort.P, KeyShort.META_CTRL_ON, "x") == "\u2066Ctrl+P\u2069", "eticheta ctrl+p")
        check(KeyShort.label(KeyShort.COMMA, KeyShort.META_CTRL_ON, "x") == "\u2066Ctrl+,\u2069", "eticheta ctrl+,")

        check(KeyShort.arrow(true, false) == KeyShort.RIGHT, "inainte = dreapta")
        check(KeyShort.arrow(false, false) == KeyShort.LEFT, "inapoi = stanga")
        check(KeyShort.arrow(true, true) == KeyShort.LEFT, "rtl: inainte = stanga")
        check(KeyShort.arrow(false, true) == KeyShort.RIGHT, "rtl: inapoi = dreapta")

        check(KeyShort.label(KeyShort.RIGHT, KeyShort.META_CTRL_ON, "Spatiu") == "\u2066Ctrl+\u2192\u2069", "eticheta ctrl+dreapta")
        check(KeyShort.label(KeyShort.SPACE, 0, "Spatiu") == "\u2066Spatiu\u2069", "eticheta spatiu")
        check(KeyShort.label(KeyShort.M, KeyShort.META_SHIFT_ON, "x") == "\u2066Shift+M\u2069", "eticheta shift+m")
        check(KeyShort.label(KeyShort.BACKSLASH, 0, "x") == "\u2066\\\u2069", "eticheta backslash")
        check(KeyShort.label(KeyShort.SLASH, KeyShort.META_CTRL_ON, "x") == "\u2066Ctrl+/\u2069", "eticheta ctrl+/")
        check(KeyShort.label(66, 0, "x") == "", "tasta necunoscuta")
        check(KeyShort.label(KeyShort.Z, KeyShort.META_CTRL_ON, "x") == "\u2066Ctrl+Z\u2069", "eticheta ctrl+z")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
