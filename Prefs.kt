package com.aditya.mutebutton

import android.content.Context

object Prefs {
    const val MODE_MUTE = 0
    const val MODE_LEVEL = 1

    private fun sp(c: Context) = c.getSharedPreferences("mute_prefs", Context.MODE_PRIVATE)

    fun enabled(c: Context) = sp(c).getBoolean("enabled", false)
    fun setEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("enabled", v).apply()

    fun mode(c: Context) = sp(c).getInt("mode", MODE_MUTE)
    fun setMode(c: Context, v: Int) = sp(c).edit().putInt("mode", v).apply()

    fun level(c: Context) = sp(c).getInt("level", 20)
    fun setLevel(c: Context, v: Int) = sp(c).edit().putInt("level", v).apply()

    // Volume index to go back to after the button lowered it (-1 = none saved)
    fun restoreVolume(c: Context) = sp(c).getInt("restore", -1)
    fun setRestoreVolume(c: Context, v: Int) = sp(c).edit().putInt("restore", v).apply()

    fun posX(c: Context) = sp(c).getInt("x", -1)
    fun posY(c: Context) = sp(c).getInt("y", -1)
    fun setPos(c: Context, x: Int, y: Int) = sp(c).edit().putInt("x", x).putInt("y", y).apply()
    fun resetPos(c: Context) = sp(c).edit().remove("x").remove("y").apply()
}
