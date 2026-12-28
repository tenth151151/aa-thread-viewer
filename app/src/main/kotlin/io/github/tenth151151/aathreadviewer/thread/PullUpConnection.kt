package io.github.tenth151151.aathreadviewer.thread

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity

// 指の動きに掛けて、引いた量にする係数。先頭の操作 (material3 1.5.0 の `PullToRefresh.kt`) の private な `DragMultiplier` と同じ値である。
private const val DRAG_MULTIPLIER = 0.5f

/**
 * 一覧の末尾からさらに上へ引っ張って離すと、更新を始める nested scroll の受け手。
 * 先頭専用の material3 の `pullToRefresh` を、上下を逆にした形にする。
 *
 * [thresholdPx] は、引いた量がこれを超えた状態で離すと始める値。[isUpdating] が true の間は、引っ張りを受けない。
 * [isPressed] が false の間は、引いた量を足さない。ホイール、キー、読み上げのスクロールの操作は、指の操作と同じ区分で届くためである。
 * [onPulled] には、指の操作で引いた量が変わるたびに、印の位置 (1 がしきい値) を渡す。
 * [onReleased] は、引いた分があるまま指を離したときに呼ぶ。[onUpdate] は、更新を始めるときに呼ぶ。
 */
internal class PullUpConnection(
    private val thresholdPx: Float,
    private val isUpdating: () -> Boolean,
    private val isPressed: () -> Boolean,
    private val onPulled: (Float) -> Unit,
    private val onReleased: () -> Unit,
    private val onUpdate: () -> Unit,
) : NestedScrollConnection {
    // 上へ引いた指の動きの長さ。0 より小さくしない。
    private var distance = 0f

    /** 引いた分があるかどうか。更新の途中は false。 */
    val hasPulled: Boolean get() = !isUpdating() && distance > 0f

    // 一覧がスクロールする前に、指を戻した分を引いた量から引く。
    override fun onPreScroll(
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (isUpdating() || source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
        val used = minOf(available.y, distance)
        if (used == 0f) return Offset.Zero
        distance -= used
        onPulled(indicatorFraction())
        return Offset(0f, used)
    }

    // 画面に触れている間に、一覧がスクロールに使わずに残した上向きの分を足す。
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (isUpdating() || !isPressed() || source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
        distance -= available.y
        onPulled(indicatorFraction())
        return Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val pulled = hasPulled
        val started = pulled && distance * DRAG_MULTIPLIER > thresholdPx
        // 引いた分があるときは、引いた向き (上向き) の勢いを一覧に渡さない。
        val used = if (pulled) minOf(available.y, 0f) else 0f
        distance = 0f
        if (pulled) onReleased()
        if (started) onUpdate()
        return Velocity(0f, used)
    }

    /** 引いた量を捨てる。引っ張っている途中で更新が始まったときに呼ぶ。 */
    fun reset() {
        distance = 0f
    }

    // 印の位置。しきい値を超えた分は、伸びをだんだん小さくし、2 で止める。式は、material3 1.5.0 の `calculateVerticalOffset` と同じである。
    private fun indicatorFraction(): Float {
        val progress = distance * DRAG_MULTIPLIER / thresholdPx
        if (progress <= 1f) return progress
        val tension = (progress - 1f).coerceAtMost(2f)
        return 1f + tension - tension * tension / 4
    }
}
