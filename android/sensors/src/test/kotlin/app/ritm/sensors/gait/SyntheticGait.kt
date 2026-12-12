package app.ritm.sensors.gait

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.random.Random

/**
 * Synthetic accelerometer recordings: a heel-strike pulse at every step on top of gravity, with
 * sensor noise and a phone held at a random, fixed orientation.
 */
object SyntheticGait {
    const val G = 9.81

    /** Magnitude samples at [hz] for the given step times (ms), from [startMs] to [endMs]. */
    fun magnitudes(
        stepTimesMs: List<Long>,
        startMs: Long,
        endMs: Long,
        hz: Int = 50,
        amplitude: Double = 3.0,
        noise: Double = 0.25,
        seed: Int = 7,
    ): List<Pair<Long, Double>> {
        val rnd = Random(seed)
        val dt = 1000L / hz
        return (startMs until endMs step dt).map { t ->
            var m = G
            for (s in stepTimesMs) {
                val d = (t - s).toDouble()
                if (d < -300 || d > 400) continue
                // Impact peak followed by a smaller rebound, like a pocketed phone.
                m += amplitude * exp(-(d * d) / (2 * 45.0 * 45.0)) -
                    0.35 * amplitude * exp(-((d - 160) * (d - 160)) / (2 * 70.0 * 70.0))
            }
            m += noise * (rnd.nextDouble() * 2 - 1)
            // Slow sway of the body.
            m += 0.15 * cos(2 * PI * t / 3700.0)
            t to m
        }
    }

    /** Step times at a steady cadence with Gaussian jitter of [jitterMs]. */
    fun steadySteps(startMs: Long, count: Int, cadenceSpm: Double, jitterMs: Double = 0.0, seed: Int = 1): List<Long> {
        val rnd = java.util.Random(seed.toLong())
        val interval = 60_000.0 / cadenceSpm
        var t = startMs.toDouble()
        return List(count) {
            t += interval + rnd.nextGaussian() * jitterMs
            t.toLong()
        }
    }

    fun detect(samples: List<Pair<Long, Double>>): List<Long> {
        val d = StepDetector()
        return samples.mapNotNull { (t, m) -> d.addMagnitude(t, m) }
    }
}
