package app.ziyuanbao.tg

import app.ziyuanbao.core.tg.TDEngine

/** Stub factory used when built with `-Pidj.tdlib=false`. */
object TDEngineFactory {
    val available: Boolean = false
    fun make(): TDEngine? = null
}
