package app.ritm.keyboard.timing

/** Order statistics used by the keyboard metrics. */
object TimingStats {

    /** Quantile with linear interpolation between order statistics (R type 7, NumPy default). */
    fun quantile(sorted: List<Double>, q: Double): Double {
        require(sorted.isNotEmpty()) { "no values" }
        require(q in 0.0..1.0)
        val pos = (sorted.size - 1) * q
        val lo = kotlin.math.floor(pos).toInt()
        val hi = kotlin.math.ceil(pos).toInt()
        return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo)
    }

    fun median(values: List<Double>): Double = quantile(values.sorted(), 0.5)

    /** Interquartile range Q3 - Q1. */
    fun iqr(values: List<Double>): Double {
        val sorted = values.sorted()
        return quantile(sorted, 0.75) - quantile(sorted, 0.25)
    }
}
