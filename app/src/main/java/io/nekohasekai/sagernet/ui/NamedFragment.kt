package io.nekohasekai.sagernet.ui

import androidx.fragment.app.Fragment

abstract class NamedFragment : Fragment {

    constructor() : super()
    constructor(contentLayoutId: Int) : super(contentLayoutId)

    private val name by lazy { name0() }
    fun name() = name
    protected abstract fun name0(): String

    /**
     * Place the D-pad focus on this page's first meaningful control.
     * Returns false when the page has nothing better to offer than its own root layout.
     */
    open fun focusContent(): Boolean = false

}