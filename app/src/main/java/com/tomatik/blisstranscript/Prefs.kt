package com.tomatik.blisstranscript

import android.content.Context

class Prefs(context: Context) {
    val sp = context.getSharedPreferences("bliss", Context.MODE_PRIVATE)

    var cipherId: String
        get() = sp.getString("cipher", "binary")!!
        set(v) = sp.edit().putString("cipher", v).apply()

    var params: Params
        get() = Params(sp.getString("lang", "ru")!!, sp.getInt("shift", 3), sp.getString("key", "bliss")!!, sp.getInt("rails", 3))
        set(v) = sp.edit().putString("lang", v.lang).putInt("shift", v.shift).putString("key", v.key).putInt("rails", v.rails).apply()

    var bubble: Boolean
        get() = sp.getBoolean("bubble", true)
        set(v) = sp.edit().putBoolean("bubble", v).apply()

    /** Отдельный кружок «перевести». */
    var quick: Boolean
        get() = sp.getBoolean("quick", true)
        set(v) = sp.edit().putBoolean("quick", v).apply()
}
