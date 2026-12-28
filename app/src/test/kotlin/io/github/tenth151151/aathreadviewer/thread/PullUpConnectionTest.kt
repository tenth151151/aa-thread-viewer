package io.github.tenth151151.aathreadviewer.thread

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PullUpConnectionTest {
    private val fractions = mutableListOf<Float>()
    private var updateCount = 0
    private var releaseCount = 0
    private var isUpdating = false
    private var isPressed = true

    // しきい値は 100px にする。引いた量に 0.5 を掛けた値と比べるので、指の動きでは 200px がしきい値である。
    private val connection =
        PullUpConnection(
            thresholdPx = 100f,
            isUpdating = { isUpdating },
            isPressed = { isPressed },
            onPulled = { fractions += it },
            onReleased = { releaseCount++ },
            onUpdate = { updateCount++ },
        )

    private fun pullUp(
        pixels: Float,
        source: NestedScrollSource = NestedScrollSource.UserInput,
    ): Offset = connection.onPostScroll(consumed = Offset.Zero, available = Offset(0f, -pixels), source = source)

    private fun drag(
        pixels: Float,
        source: NestedScrollSource = NestedScrollSource.UserInput,
    ): Offset = connection.onPreScroll(available = Offset(0f, pixels), source = source)

    private suspend fun release(velocity: Float = 0f): Velocity = connection.onPreFling(Velocity(0f, velocity))

    @Test
    fun `指の操作で一覧が残した上向きの分を使い、引いた量の半分を印に伝える`() {
        assertEquals(Offset(0f, -60f), pullUp(60f))
        pullUp(40f)

        assertEquals(listOf(0.3f, 0.5f), fractions)
    }

    @Test
    fun `勢いのスクロールの分は数えない`() {
        assertEquals(Offset.Zero, pullUp(60f, source = NestedScrollSource.SideEffect))

        assertEquals(emptyList<Float>(), fractions)
    }

    @Test
    fun `下向きに残った分は使わず、引いた量も変えない`() {
        assertEquals(Offset.Zero, pullUp(-60f))

        assertEquals(emptyList<Float>(), fractions)
    }

    @Test
    fun `指を戻した分は、引いた量を減らすのに使う`() {
        pullUp(100f)

        assertEquals(Offset(0f, 40f), drag(40f))

        assertEquals(listOf(0.5f, 0.3f), fractions)
    }

    @Test
    fun `指を戻しても、引いた量より多くは使わない`() {
        pullUp(100f)

        assertEquals(Offset(0f, 100f), drag(150f))
        assertEquals(Offset.Zero, drag(10f))
        pullUp(20f)

        assertEquals(listOf(0.5f, 0f, 0.1f), fractions)
    }

    @Test
    fun `しきい値を超えて離すと更新を始める`() =
        runTest {
            pullUp(201f)

            release()

            assertEquals(1, updateCount)
        }

    @Test
    fun `しきい値ちょうどで離すと更新を始めない`() =
        runTest {
            pullUp(200f)

            release()

            assertEquals(0, updateCount)
        }

    @Test
    fun `超えたあとに指を戻してから離すと更新を始めない`() =
        runTest {
            pullUp(250f)
            drag(60f)

            release()

            assertEquals(0, updateCount)
        }

    @Test
    fun `離したら、始めても始めなくても引いた量は0に戻る`() =
        runTest {
            pullUp(201f)
            release()
            release()
            assertEquals(1, updateCount)

            pullUp(150f)
            release()
            pullUp(60f)
            release()
            assertEquals(1, updateCount)
        }

    @Test
    fun `更新の途中は引っ張りを受けない`() =
        runTest {
            isUpdating = true

            assertEquals(Offset.Zero, pullUp(250f))
            release()

            assertEquals(emptyList<Float>(), fractions)
            assertEquals(0, updateCount)
        }

    @Test
    fun `引いている途中で更新が始まったら、離しても始めない`() =
        runTest {
            pullUp(250f)
            isUpdating = true

            release()

            assertEquals(0, updateCount)
        }

    @Test
    fun `引いた量を捨てると、そのあとに離しても始めない`() =
        runTest {
            pullUp(250f)

            connection.reset()
            release()

            assertEquals(0, updateCount)
        }

    @Test
    fun `引いた分があるときは、上向きの勢いを使う`() =
        runTest {
            pullUp(60f)

            assertEquals(Velocity(0f, -500f), release(velocity = -500f))
        }

    @Test
    fun `引いた分があるときも、下向きの勢いは使わない`() =
        runTest {
            pullUp(60f)

            assertEquals(Velocity.Zero, release(velocity = 500f))
        }

    @Test
    fun `引いた分がないときは、勢いを使わない`() =
        runTest {
            assertEquals(Velocity.Zero, release(velocity = -500f))
        }

    @Test
    fun `更新の途中は、指を戻しても印を動かさず、勢いも使わない`() =
        runTest {
            pullUp(60f)
            isUpdating = true

            assertEquals(Offset.Zero, drag(20f))
            assertEquals(Velocity.Zero, release(velocity = -500f))

            assertEquals(listOf(0.3f), fractions)
            assertEquals(0, releaseCount)
        }

    @Test
    fun `引いた分があるまま離すと、印を戻すように伝える`() =
        runTest {
            release()
            assertEquals(0, releaseCount)

            pullUp(60f)
            release()

            assertEquals(1, releaseCount)
        }

    @Test
    fun `しきい値を超えた分の印は、先頭の操作と同じく、伸びをだんだん小さくする`() {
        // 指の動き 400px は、引いた量の半分が 200px で、しきい値の 2 倍である。
        pullUp(400f)
        // しきい値の 3 倍より先は、伸びない。
        pullUp(200f)
        pullUp(200f)

        assertEquals(listOf(1.75f, 2f, 2f), fractions)
    }

    @Test
    fun `勢いのスクロールの下向きの分では、引いた量を減らさない`() {
        pullUp(100f)

        assertEquals(Offset.Zero, drag(40f, source = NestedScrollSource.SideEffect))

        assertEquals(listOf(0.5f), fractions)
    }

    @Test
    fun `指を戻す向きでない分は、引いた分があっても使わない`() {
        pullUp(60f)

        assertEquals(Offset.Zero, drag(-20f))

        assertEquals(listOf(0.3f), fractions)
        assertEquals(Offset(0f, 60f), drag(100f))
    }

    @Test
    fun `引くと、引いた分があると答える`() {
        assertFalse(connection.hasPulled)

        pullUp(60f)

        assertTrue(connection.hasPulled)
    }

    @Test
    fun `指を戻し切ると、引いた分がないと答える`() {
        pullUp(60f)
        drag(40f)
        assertTrue(connection.hasPulled)

        drag(40f)

        assertFalse(connection.hasPulled)
    }

    @Test
    fun `離すと、引いた分がないと答える`() =
        runTest {
            pullUp(60f)
            assertTrue(connection.hasPulled)

            release()

            assertFalse(connection.hasPulled)
        }

    @Test
    fun `引いた量を捨てると、引いた分がないと答える`() {
        pullUp(60f)
        assertTrue(connection.hasPulled)

        connection.reset()

        assertFalse(connection.hasPulled)
    }

    @Test
    fun `更新が始まったら、引いた量を捨てる前でも、引いた分がないと答える`() {
        pullUp(60f)
        assertTrue(connection.hasPulled)

        isUpdating = true

        assertFalse(connection.hasPulled)
    }

    @Test
    fun `指が画面に触れていないときの分は、引いた量に足さず、印にも伝えない`() =
        runTest {
            // ホイール、キー、読み上げの操作は、指の操作と同じ区分で届くが、画面には触れていない。
            isPressed = false

            assertEquals(Offset.Zero, pullUp(250f))
            release()

            assertFalse(connection.hasPulled)
            assertEquals(emptyList<Float>(), fractions)
            assertEquals(0, updateCount)
        }

    @Test
    fun `離す処理は指が離れたあとに来るので、触れていなくても更新を始める`() =
        runTest {
            pullUp(201f)
            isPressed = false

            release()

            assertEquals(1, updateCount)
        }
}
