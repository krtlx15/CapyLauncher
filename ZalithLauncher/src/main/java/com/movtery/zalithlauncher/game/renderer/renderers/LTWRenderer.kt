/* Capy Launcher - GPL-3.0 */

package com.movtery.zalithlauncher.game.renderer.renderers

import com.movtery.zalithlauncher.game.renderer.RendererInterface

/** LTW (Large Thin Wrapper, LGPL-3.0): OpenGL core -> OpenGL ES 3. */
object LTWRenderer : RendererInterface {
    override fun getRendererId(): String = "opengles3"

    override fun getUniqueIdentifier(): String = "c4b1f6a2-9d3e-4f57-8a21-6e0d5b7c9a14"

    override fun getRendererName(): String = "LTW"

    override fun getMinMCVersion(): String = "1.17"

    override fun getRendererEnv(): Lazy<Map<String, String>> = lazy {
        mapOf("LIBGL_ES" to "3", "LIBGL_NOERROR" to "1")
    }

    override fun getDlopenLibrary(): Lazy<List<String>> = lazy { emptyList() }

    override fun getRendererLibrary(): String = "libltw.so"

    override fun getRendererEGL(): String = "libltw.so"
}
