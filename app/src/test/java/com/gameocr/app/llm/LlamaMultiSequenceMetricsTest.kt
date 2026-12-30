package com.gameocr.app.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LlamaMultiSequenceMetricsTest {

    @Test
    fun parseNativeMetrics_acceptsOnlyCompleteFinitePayload_tableDriven() {
        data class Case(
            val name: String,
            val values: DoubleArray?,
            val expected: LlamaMultiSequence.Metrics?,
        )

        listOf(
            Case(
                name = "valid native phase metrics",
                values = doubleArrayOf(0.1, 611.0, 1_430.0, 2_041.1, 30.0, 39.0),
                expected = LlamaMultiSequence.Metrics(0.1, 611.0, 1_430.0, 2_041.1, 30, 39),
            ),
            Case("missing payload", null, null),
            Case("request did not reach decode", DoubleArray(6) { Double.NaN }, null),
            Case("wrong field count", doubleArrayOf(1.0, 2.0), null),
            Case("negative duration", doubleArrayOf(-1.0, 2.0, 3.0, 4.0, 5.0, 6.0), null),
            Case("non finite duration", doubleArrayOf(Double.NaN, 2.0, 3.0, 4.0, 5.0, 6.0), null),
            Case("fractional token count", doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.5, 6.0), null),
        ).forEach { case ->
            val actual = LlamaMultiSequence.parseNativeMetrics(case.values)
            if (case.expected == null) {
                assertNull(case.name, actual)
            } else {
                assertEquals(case.name, case.expected, actual)
            }
        }
    }

    @Test
    fun addsTimingsAndTokenCountsAcrossNativeCalls() {
        val firstBatch = LlamaMultiSequence.Metrics(1.0, 20.0, 30.0, 53.0, 40, 5)
        val retry = LlamaMultiSequence.Metrics(2.0, 10.0, 0.0, 13.0, 20, 0)
        assertEquals(LlamaMultiSequence.Metrics(3.0, 30.0, 30.0, 66.0, 60, 5), firstBatch + retry)
    }
}
