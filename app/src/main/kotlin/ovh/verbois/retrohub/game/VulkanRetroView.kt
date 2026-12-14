package ovh.verbois.retrohub.game

import android.content.Context
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView

/** The surface a [VulkanEngine] presents on. It only reports when the surface comes and goes. */
internal class VulkanRetroView(context: Context) :
    SurfaceView(context),
    SurfaceHolder.Callback {
    interface Listener {
        fun surfaceAvailable(surface: Surface)

        /** Must not return before the engine stopped using the surface. */
        fun surfaceGone()
    }

    var listener: Listener? = null
        set(value) {
            field = value
            val surface = holder.surface
            if (value != null && surface != null && surface.isValid) value.surfaceAvailable(surface)
        }

    init {
        holder.addCallback(this)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        listener?.surfaceAvailable(holder.surface)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        listener?.surfaceGone()
    }
}
