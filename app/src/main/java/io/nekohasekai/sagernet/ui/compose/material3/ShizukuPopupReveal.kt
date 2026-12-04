package io.nekohasekai.sagernet.ui.compose.material3

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.max

/**
 * The same menu enter animation as [ShizukuDropdownMenu], applied to the classic
 * `android.support.v7.widget.PopupMenu` / toolbar overflow menus that this app still shows.
 *
 * Those windows are created by AppCompat and the `PopupWindow` instance is private, so instead of
 * rebuilding them the animation is attached to the popup's own decor view and only clips its
 * drawing: no menu is replaced, no item is re-rendered, nothing about the size, the position or the
 * content changes. If anything about the popup does not look like a popup, the hook does nothing
 * and the menu appears exactly as before.
 *
 * Installed from `SagerNet.onCreate`; the per-activity [LayoutInflater.Factory2] is chained, not
 * replaced, and it only ever instantiates menu item views (every other tag returns `null` so that
 * the framework and AppCompat keep doing exactly what they did before).
 */
object ShizukuPopupReveal {

    private const val REVEAL_SPEED = 4096f
    private const val REVEAL_MIN_MS = 150
    private const val REVEAL_MAX_MS = 300

    private const val ROW_STAGGER_MS = 30f
    private const val ROW_ALPHA_MS = 200f
    private const val ROW_SLIDE_MS = 275f
    private const val ROW_SLIDE_FRACTION = 0.2f

    private const val UNIT_DP = 56f
    private const val FIRST_ROW_FRACTION = 0.2f

    private val animatedRoots: MutableSet<View> =
        Collections.newSetFromMap(WeakHashMap<View, Boolean>())

    @Volatile
    private var installed = false

    fun install(application: Application) {
        if (installed) return
        installed = true
        try {
            application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                // AppCompat has already installed its own factory by now, so the existing one is
                // chained instead of replaced (see installFactory).
                try {
                    val inflater = activity.layoutInflater
                    val existing = inflater.factory2
                    if (existing is MenuRevealFactory) return
                    installFactory(inflater, MenuRevealFactory(activity, existing))
                } catch (throwable: Throwable) {
                    // The animation is cosmetic; never let it break the activity.
                }
            }

            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
            })
        } catch (throwable: Throwable) {
            // Ignore: menus simply keep their stock behaviour.
        }
    }

    /**
     * `LayoutInflater.setFactory2` throws as soon as any factory has been set, and AppCompat always
     * sets its own first, so the field is written directly: the framework only ever reads
     * `mFactory2`. Returns false (and the menus keep their stock behaviour) if that is not possible.
     */
    private fun installFactory(inflater: LayoutInflater, factory: LayoutInflater.Factory2): Boolean =
        try {
            val field = LayoutInflater::class.java.getDeclaredField("mFactory2")
            field.isAccessible = true
            field.set(inflater, factory)
            true
        } catch (throwable: Throwable) {
            false
        }

    /**
     * Chains the existing factory (AppCompat installs its own before `onActivityCreated`) and only
     * takes over for menu item views, which is where the animation needs a hook on attachment.
     */
    private class MenuRevealFactory(
        private val activity: Activity,
        private val base: LayoutInflater.Factory2?,
    ) : LayoutInflater.Factory2 {

        override fun onCreateView(name: String, context: Context, attrs: AttributeSet): View? =
            onCreateView(null, name, context, attrs)

        override fun onCreateView(
            parent: View?,
            name: String,
            context: Context,
            attrs: AttributeSet,
        ): View? {
            val fromBase = base?.onCreateView(parent, name, context, attrs)
            if (!name.contains("MenuItemView")) return fromBase
            val view = fromBase ?: instantiate(name, context, attrs) ?: return null
            view.addOnAttachStateChangeListener(MenuItemAttachWatcher(activity))
            return view
        }

        private fun instantiate(name: String, context: Context, attrs: AttributeSet): View? = try {
            val type = Class.forName(name)
            type.getConstructor(Context::class.java, AttributeSet::class.java)
                .newInstance(context, attrs) as? View
        } catch (throwable: Throwable) {
            null
        }
    }

    private class MenuItemAttachWatcher(private val activity: Activity) :
        View.OnAttachStateChangeListener {

        override fun onViewAttachedToWindow(view: View) {
            view.removeOnAttachStateChangeListener(this)
            view.post { reveal(view, activity) }
        }

        override fun onViewDetachedFromWindow(view: View) = Unit
    }

    private fun reveal(anchor: View, activity: Activity, attempt: Int = 0) {
        val root = anchor.rootView ?: return
        if (root === activity.window?.decorView) return
        if (!root.javaClass.name.contains("Popup")) return
        if (root.width <= 0 || root.height <= 0) {
            if (attempt < 8) root.post { reveal(anchor, activity, attempt + 1) }
            return
        }
        synchronized(animatedRoots) {
            if (!animatedRoots.add(root)) return
        }

        val density = anchor.resources.displayMetrics.density
        val unitPx = UNIT_DP * density
        val rowHeight = if (anchor.height > 0) anchor.height.toFloat() else 48f * density

        val anchorLocation = IntArray(2)
        anchor.getLocationInWindow(anchorLocation)
        val rootLocation = IntArray(2)
        root.getLocationInWindow(rootLocation)
        val firstRowTop = (anchorLocation[1] - rootLocation[1]).toFloat()
        val firstRowCentre = firstRowTop + rowHeight / 2f

        val width = root.width.toFloat()
        val height = root.height.toFloat()
        val clipMillis =
            ((max(width, height) / REVEAL_SPEED) * 1000f).toInt().coerceIn(REVEAL_MIN_MS, REVEAL_MAX_MS)

        val full = Rect(0, 0, root.width, root.height)
        val startLeft = 0f
        val startTop = firstRowCentre - rowHeight * FIRST_ROW_FRACTION
        val startBottom = firstRowCentre + rowHeight * FIRST_ROW_FRACTION
        val clip = Rect()

        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = clipMillis.toLong()
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                val fraction = animator.animatedFraction
                val t = 1f - (1f - fraction) * (1f - fraction)
                clip.set(
                    (startLeft + (full.left - startLeft) * t).toInt(),
                    (startTop + (full.top - startTop) * t).toInt(),
                    (unitPx + (full.right - unitPx) * t).toInt(),
                    (startBottom + (full.bottom - startBottom) * t).toInt(),
                )
                root.clipBounds = clip
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    root.clipBounds = null
                }
            })
            start()
        }

        revealRows(root)
    }

    /**
     * Per-row part of the animation, on the real menu item views: `30 ms` stagger, alpha over
     * 200 ms and a translationY of 20% of the row height over 275 ms.
     */
    private fun revealRows(root: View) {
        val list = findList(root) ?: return
        val count = list.childCount
        if (count == 0) return
        val rows = List(count) { list.getChildAt(it) }
        val totalMillis = ROW_STAGGER_MS * count + max(ROW_ALPHA_MS, ROW_SLIDE_MS)

        ValueAnimator.ofFloat(0f, totalMillis).apply {
            duration = totalMillis.toLong()
            addUpdateListener { animator ->
                val elapsed = animator.animatedValue as Float
                rows.forEachIndexed { index, row ->
                    val delay = ROW_STAGGER_MS * index
                    val alphaProgress = ((elapsed - delay) / ROW_ALPHA_MS).coerceIn(0f, 1f)
                    row.alpha = alphaProgress * alphaProgress
                    val slideProgress = ((elapsed - delay) / ROW_SLIDE_MS).coerceIn(0f, 1f)
                    val eased = 1f - (1f - slideProgress) * (1f - slideProgress)
                    row.translationY = row.height * ROW_SLIDE_FRACTION * (1f - eased)
                }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    rows.forEach { row ->
                        row.alpha = 1f
                        row.translationY = 0f
                    }
                }
            })
            start()
        }
    }

    private fun findList(root: View): ViewGroup? {
        val candidates = ArrayDeque<View>()
        candidates.add(root)
        while (candidates.isNotEmpty()) {
            val view = candidates.removeFirst()
            if (view !== root && view is ViewGroup) {
                val name = view.javaClass.name
                if (name.contains("ListView") || name.contains("RecyclerView")) return view
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) {
                    candidates.add(view.getChildAt(index))
                }
            }
        }
        return null
    }
}
