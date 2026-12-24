package com.allthis.ios.data

import platform.UIKit.UIApplication

/** Pantalla siempre encendida mientras alguien la necesite. iOS solo tiene un interruptor: sin contar quién lo usa, el primero que acaba se lo apaga a los demás. En el hilo principal. */
internal object Awake {
    private val owners = mutableSetOf<Any>()
    fun hold(who: Any) { owners += who; set() }
    fun drop(who: Any) { owners -= who; set() }
    private fun set() { UIApplication.sharedApplication.setIdleTimerDisabled(owners.isNotEmpty()) }
}
