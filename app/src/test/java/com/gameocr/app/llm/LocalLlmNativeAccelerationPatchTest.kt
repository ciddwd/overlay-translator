package com.gameocr.app.llm

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLlmNativeAccelerationPatchTest {

    @Test
    fun nativeRouting_selectsOneBackendAndPreservesCpuFallback() {
        val source = listOf(
            File("../llama-android/src/main/cpp/llama_thread_policy.cpp"),
            File("llama-android/src/main/cpp/llama_thread_policy.cpp"),
        ).firstOrNull(File::isFile)?.readText()
            ?: error("llama_thread_policy.cpp not found")

        data class Case(
            val name: String,
            val marker: String,
        )

        listOf(
            Case(
                "CPU mode supplies an explicit empty device list",
                "ggml_backend_dev_t no_offload_devices[] = {nullptr}",
            ),
            Case(
                "GPU mode supplies only the selected device",
                "params.devices = device == nullptr ? no_offload_devices : offload_devices",
            ),
            Case(
                "requested acceleration is configured before model load",
                "configure_model_acceleration(params, device, initialization_requested_gpu_layers)",
            ),
            Case(
                "failed GPU load explicitly falls back to CPU devices",
                "configure_model_acceleration(params, nullptr, 0)",
            ),
            Case(
                "auto mode prefers Adreno OpenCL and explicit OpenCL can fall back to CPU",
                "if (adreno != nullptr || requested_backend == \"opencl\") return adreno;",
            ),
            Case(
                "runtime log exposes effective device selection",
                "nGpuLayers=%d devices=%s",
            ),
        ).forEach { case ->
            assertTrue(case.name, source.contains(case.marker))
        }

        assertEquals(
            "acceleration configuration must cover initial load and CPU fallback only",
            2,
            Regex("configure_model_acceleration\\(params, ").findAll(source).count(),
        )

        val openClStartup = source.substringAfter("if (!opencl_load_attempted && !backend_directory.empty()) {")
            .substringBefore("ggml_backend_load((backend_directory")
        assertTrue("the Q6_K workaround must run before loading OpenCL",
            openClStartup.contains("setenv(\"GGML_OPENCL_Q6_K_DP4A_ACT_VLOAD4\", \"0\", 1)"))
    }
}
