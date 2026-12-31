// Appended to the generated ai_chat.cpp translation unit by CMakeLists.txt.
// Sequence 0 retains the reusable system prompt. Sequences 1..8 are independent requests.

#include <cctype>
#include <array>

namespace {

constexpr int GAMEOCR_MAX_PARALLEL_SEQUENCES = 8;
constexpr int GAMEOCR_MULTI_METRICS_FIELD_COUNT = 6;

static std::array<jdouble, GAMEOCR_MULTI_METRICS_FIELD_COUNT> gameocr_last_multi_metrics{};
static bool gameocr_last_multi_metrics_valid = false;

// Both generation paths run callbacks inline. No JNI references outlive this call.
struct gameocr_sequence_completion {
    JNIEnv * env;
    jobject target;
    jmethodID method = nullptr;

    gameocr_sequence_completion(JNIEnv * env, jobject target) : env(env), target(target) {
        if (!target) return;
        auto cls = env->GetObjectClass(target);
        if (!cls) return;
        method = env->GetMethodID(cls, "completed", "(ILjava/lang/String;I)V");
        env->DeleteLocalRef(cls);
    }

    bool send(int index, const std::string & text, int tokens) const {
        if (!target) return true;
        auto value = env->NewStringUTF(text.c_str());
        if (!value) return false;
        env->CallVoidMethod(target, method, index, value, tokens);
        env->DeleteLocalRef(value);
        return !env->ExceptionCheck();
    }
};

struct gameocr_multi_sequence_state {
    llama_seq_id seq_id = -1;
    llama_tokens prompt_tokens;
    common_sampler * sampler = nullptr;
    std::string output;
    int32_t position = 0;
    int32_t logit_index = -1;
    int32_t predict_length = 0;
    int32_t max_output_lines = 0;
    int32_t generated_tokens = 0;
    int32_t output_newlines = 0;
    bool finished = false;
    bool stopped_for_line_limit = false;
    bool stopped_for_token_limit = false;
};

struct gameocr_multi_resources {
    common_batch batch;
    std::vector<common_sampler *> samplers;

    ~gameocr_multi_resources() {
        for (auto * sampler : samplers) {
            common_sampler_free(sampler);
        }
    }
};

struct gameocr_multi_state_reset {
    llama_memory_t memory;

    explicit gameocr_multi_state_reset(llama_memory_t memory) : memory(memory) {
    }

    ~gameocr_multi_state_reset() {
        for (llama_seq_id seq_id = 1; seq_id <= GAMEOCR_MAX_PARALLEL_SEQUENCES; ++seq_id) {
            llama_memory_seq_rm(memory, seq_id, -1, -1);
        }
        llama_memory_seq_rm(memory, 0, system_prompt_position, -1);
        current_position = system_prompt_position;
        reset_short_term_states();
        if (g_sampler != nullptr) {
            common_sampler_reset(g_sampler);
        }
        const bool keep_system_message =
                !chat_msgs.empty() && chat_msgs.front().role == ROLE_SYSTEM;
        chat_msgs.resize(keep_system_message ? 1 : 0);
    }
};

static std::string gameocr_format_independent_user_prompt(const std::string & prompt) {
    if (!common_chat_templates_was_explicit(g_chat_templates.get())) {
        return prompt;
    }

    std::vector<common_chat_msg> base_messages;
    if (!chat_msgs.empty() && chat_msgs.front().role == ROLE_SYSTEM) {
        base_messages.push_back(chat_msgs.front());
    }
    common_chat_msg user_message;
    user_message.role = ROLE_USER;
    user_message.content = prompt;
    return common_chat_format_single(
            g_chat_templates.get(),
            base_messages,
            user_message,
            true,
            /* use_jinja */ false);
}

static jobjectArray gameocr_multi_fail(const char * reason, const int sequence_count) {
    gameocr_last_multi_metrics_valid = false;
    LOGe(
            "MULTI failed reason=%s sequences=%d",
            reason,
            sequence_count);
    return nullptr;
}

static int gameocr_effective_user_prompt_batch_tokens(
        JNIEnv * env,
        jobjectArray jprompts) {
    if (g_context == nullptr || g_chat_templates == nullptr || jprompts == nullptr) {
        return -1;
    }

    const int prompt_count = env->GetArrayLength(jprompts);
    if (prompt_count < 1 || prompt_count > GAMEOCR_MAX_PARALLEL_SEQUENCES) {
        return -1;
    }

    const bool has_chat_template =
            common_chat_templates_was_explicit(g_chat_templates.get());
    std::vector<llama_tokens> tokenized_prompts;
    tokenized_prompts.reserve(prompt_count);
    for (int index = 0; index < prompt_count; ++index) {
        auto * jprompt = static_cast<jstring>(env->GetObjectArrayElement(jprompts, index));
        if (jprompt == nullptr) {
            return -1;
        }
        const char * prompt_chars = env->GetStringUTFChars(jprompt, nullptr);
        if (prompt_chars == nullptr) {
            env->DeleteLocalRef(jprompt);
            return -1;
        }
        const std::string formatted_prompt =
                gameocr_format_independent_user_prompt(prompt_chars);
        env->ReleaseStringUTFChars(jprompt, prompt_chars);
        env->DeleteLocalRef(jprompt);

        auto tokens = common_tokenize(
                g_context,
                formatted_prompt,
                has_chat_template,
                has_chat_template);
        if (tokens.empty()) {
            return -1;
        }
        tokenized_prompts.push_back(std::move(tokens));
    }

    size_t shared_prefix_tokens = tokenized_prompts.front().size();
    for (int index = 1; index < prompt_count && shared_prefix_tokens > 0; ++index) {
        shared_prefix_tokens = std::min(
                shared_prefix_tokens,
                tokenized_prompts[index].size());
        size_t token_index = 0;
        while (token_index < shared_prefix_tokens &&
                tokenized_prompts.front()[token_index] == tokenized_prompts[index][token_index]) {
            ++token_index;
        }
        shared_prefix_tokens = token_index;
    }
    size_t shortest_prompt_tokens = tokenized_prompts.front().size();
    for (const auto & prompt_tokens : tokenized_prompts) {
        shortest_prompt_tokens = std::min(shortest_prompt_tokens, prompt_tokens.size());
    }
    // generateNative keeps one private token per sequence for independent final logits.
    shared_prefix_tokens = std::min(
            shared_prefix_tokens,
            shortest_prompt_tokens > 0 ? shortest_prompt_tokens - 1 : 0);

    int effective_tokens = static_cast<int>(shared_prefix_tokens);
    for (const auto & prompt_tokens : tokenized_prompts) {
        effective_tokens += static_cast<int>(prompt_tokens.size() - shared_prefix_tokens);
    }
    return effective_tokens;
}

}  // namespace

extern "C"
JNIEXPORT jint JNICALL
Java_com_gameocr_app_llm_LlamaPromptMetrics_effectiveUserPromptBatchTokens(
        JNIEnv * env,
        jobject /*unused*/,
        jobjectArray jprompts) {
    return static_cast<jint>(gameocr_effective_user_prompt_batch_tokens(env, jprompts));
}

extern "C"
JNIEXPORT jobjectArray JNICALL
Java_com_gameocr_app_llm_LlamaMultiSequence_generateNative(
        JNIEnv * env,
        jobject /*unused*/,
        jobjectArray jprompts,
        jintArray jpredict_lengths,
        jintArray jmax_output_lines,
        jboolean mark_limit_as_invalid, jobject callback) {
    gameocr_sequence_completion completion(env, callback);
    if (callback && !completion.method) return nullptr;
    const int64_t total_started_us = ggml_time_us();
    if (g_model == nullptr || g_context == nullptr || jprompts == nullptr ||
            jpredict_lengths == nullptr || jmax_output_lines == nullptr) {
        return gameocr_multi_fail("model_not_ready", 0);
    }

    const int sequence_count = env->GetArrayLength(jprompts);
    if (sequence_count < 1 || sequence_count > GAMEOCR_MAX_PARALLEL_SEQUENCES) {
        return gameocr_multi_fail("invalid_sequence_count", sequence_count);
    }
    if (env->GetArrayLength(jpredict_lengths) != sequence_count ||
            env->GetArrayLength(jmax_output_lines) != sequence_count) {
        return gameocr_multi_fail("parameter_count", sequence_count);
    }
    if ((int) llama_n_seq_max(g_context) < sequence_count + 1) {
        return gameocr_multi_fail("context_sequence_capacity", sequence_count);
    }

    std::vector<jint> predict_lengths(sequence_count);
    std::vector<jint> max_output_lines(sequence_count);
    env->GetIntArrayRegion(jpredict_lengths, 0, sequence_count, predict_lengths.data());
    env->GetIntArrayRegion(jmax_output_lines, 0, sequence_count, max_output_lines.data());
    if (env->ExceptionCheck()) {
        return gameocr_multi_fail("parameter_read", sequence_count);
    }
    for (int index = 0; index < sequence_count; ++index) {
        if (predict_lengths[index] < 1 || max_output_lines[index] < 0) {
            return gameocr_multi_fail("invalid_limits", sequence_count);
        }
    }

    const bool has_chat_template =
            common_chat_templates_was_explicit(g_chat_templates.get());
    std::vector<gameocr_multi_sequence_state> sequences(sequence_count);
    int original_prompt_tokens = 0;
    int64_t required_kv_tokens = system_prompt_position;

    for (int index = 0; index < sequence_count; ++index) {
        auto * jprompt = static_cast<jstring>(env->GetObjectArrayElement(jprompts, index));
        if (jprompt == nullptr) {
            return gameocr_multi_fail("null_prompt", sequence_count);
        }
        const char * prompt_chars = env->GetStringUTFChars(jprompt, nullptr);
        if (prompt_chars == nullptr) {
            env->DeleteLocalRef(jprompt);
            return gameocr_multi_fail("prompt_utf8", sequence_count);
        }
        const std::string formatted_prompt =
                gameocr_format_independent_user_prompt(prompt_chars);
        env->ReleaseStringUTFChars(jprompt, prompt_chars);
        env->DeleteLocalRef(jprompt);

        auto & sequence = sequences[index];
        sequence.seq_id = index + 1;
        sequence.predict_length = predict_lengths[index];
        sequence.max_output_lines = max_output_lines[index];
        sequence.prompt_tokens = common_tokenize(
                g_context,
                formatted_prompt,
                has_chat_template,
                has_chat_template);
        if (sequence.prompt_tokens.empty()) {
            return gameocr_multi_fail("empty_prompt_tokens", sequence_count);
        }
        sequence.position = system_prompt_position + (int) sequence.prompt_tokens.size();
        original_prompt_tokens += (int) sequence.prompt_tokens.size();
        required_kv_tokens += (int64_t) sequence.prompt_tokens.size() + sequence.predict_length;
    }

    size_t shared_prefix_tokens = sequences.front().prompt_tokens.size();
    for (int index = 1; index < sequence_count && shared_prefix_tokens > 0; ++index) {
        shared_prefix_tokens = std::min(shared_prefix_tokens, sequences[index].prompt_tokens.size());
        size_t token_index = 0;
        while (token_index < shared_prefix_tokens &&
                sequences.front().prompt_tokens[token_index] == sequences[index].prompt_tokens[token_index]) {
            ++token_index;
        }
        shared_prefix_tokens = token_index;
    }
    size_t shortest_prompt_tokens = sequences.front().prompt_tokens.size();
    for (const auto & sequence : sequences) {
        shortest_prompt_tokens = std::min(shortest_prompt_tokens, sequence.prompt_tokens.size());
    }
    // Keep one private token per sequence so every final prompt logit has its own batch index.
    shared_prefix_tokens = std::min(
            shared_prefix_tokens,
            shortest_prompt_tokens > 0 ? shortest_prompt_tokens - 1 : 0);

    int decoded_prompt_tokens = (int) shared_prefix_tokens;
    for (const auto & sequence : sequences) {
        decoded_prompt_tokens += (int) sequence.prompt_tokens.size() - (int) shared_prefix_tokens;
    }
    if (decoded_prompt_tokens > (int) llama_n_batch(g_context)) {
        return gameocr_multi_fail("prompt_batch_capacity", sequence_count);
    }
    if (required_kv_tokens + OVERFLOW_HEADROOM > llama_n_ctx(g_context)) {
        return gameocr_multi_fail("context_token_capacity", sequence_count);
    }

    auto memory = llama_get_memory(g_context);
    gameocr_multi_state_reset state_reset(memory);
    llama_memory_seq_rm(memory, 0, system_prompt_position, -1);
    current_position = system_prompt_position;
    reset_short_term_states();
    if (g_sampler != nullptr) {
        common_sampler_reset(g_sampler);
    }
    const bool keep_system_message =
            !chat_msgs.empty() && chat_msgs.front().role == ROLE_SYSTEM;
    chat_msgs.resize(keep_system_message ? 1 : 0);

    for (llama_seq_id seq_id = 1; seq_id <= GAMEOCR_MAX_PARALLEL_SEQUENCES; ++seq_id) {
        llama_memory_seq_rm(memory, seq_id, -1, -1);
    }
    // Sequence 0 keeps only the loaded system prompt between calls. A request-specific shared
    // user prefix must never leak into the next generation.
    llama_memory_seq_rm(memory, 0, system_prompt_position, -1);
    gameocr_multi_resources resources;
    resources.batch = common_batch(g_context);
    resources.samplers.reserve(sequence_count);
    for (auto & sequence : sequences) {
        sequence.sampler = new_sampler(DEFAULT_SAMPLER_TEMP);
        if (sequence.sampler == nullptr) {
            return gameocr_multi_fail("sampler_init", sequence_count);
        }
        resources.samplers.push_back(sequence.sampler);
    }

    llama_perf_context_reset(g_context);
    const int64_t prefill_started_us = ggml_time_us();
    if (shared_prefix_tokens > 0) {
        resources.batch.clear();
        int32_t position = system_prompt_position;
        for (size_t token_index = 0; token_index < shared_prefix_tokens; ++token_index) {
            resources.batch.add(
                    sequences.front().prompt_tokens[token_index],
                    position++,
                    0,
                    false);
        }
        if (llama_process(g_context, LLAMA_PROCESS_TYPE_DECODE, resources.batch.get()) != 0) {
            return gameocr_multi_fail("shared_prefix_decode", sequence_count);
        }
    }
    for (auto & sequence : sequences) {
        if (system_prompt_position > 0 || shared_prefix_tokens > 0) {
            llama_memory_seq_cp(
                    memory,
                    0,
                    sequence.seq_id,
                    0,
                    system_prompt_position + (int32_t) shared_prefix_tokens);
        }
    }

    resources.batch.clear();
    for (auto & sequence : sequences) {
        int32_t position = system_prompt_position + (int32_t) shared_prefix_tokens;
        for (size_t token_index = shared_prefix_tokens;
                token_index < sequence.prompt_tokens.size();
                ++token_index) {
            const bool want_logits = token_index + 1 == sequence.prompt_tokens.size();
            if (want_logits) {
                sequence.logit_index = resources.batch.size();
            }
            resources.batch.add(
                    sequence.prompt_tokens[token_index],
                    position++,
                    sequence.seq_id,
                    want_logits);
        }
    }

    if (llama_process(g_context, LLAMA_PROCESS_TYPE_DECODE, resources.batch.get()) != 0) {
        return gameocr_multi_fail("prefill_decode", sequence_count);
    }
    const int64_t prefill_finished_us = ggml_time_us();

    int64_t first_output_us = 0;
    int64_t generation_decode_us = 0;
    int generation_decode_calls = 0;
    int total_generated_tokens = 0;

    auto sample_next = [&](gameocr_multi_sequence_state & sequence, const int32_t logit_index) {
        const llama_token token =
                common_sampler_sample(sequence.sampler, g_context, logit_index);
        common_sampler_accept(sequence.sampler, token, true);
        sequence.generated_tokens += 1;
        total_generated_tokens += 1;

        if (llama_vocab_is_eog(llama_model_get_vocab(g_model), token)) {
            sequence.finished = true;
            return;
        }

        const std::string piece = common_token_to_piece(g_context, token);
        bool starts_extra_line = false;
        size_t accepted_piece_bytes = piece.size();
        if (sequence.max_output_lines > 0) {
            for (size_t byte_index = 0; byte_index < piece.size(); ++byte_index) {
                const unsigned char byte = (unsigned char) piece[byte_index];
                if (sequence.output_newlines >= sequence.max_output_lines &&
                        !std::isspace(byte)) {
                    starts_extra_line = true;
                    accepted_piece_bytes = byte_index;
                    break;
                }
                if (byte == '\n') {
                    ++sequence.output_newlines;
                }
            }
        }
        sequence.output.append(piece, 0, accepted_piece_bytes);
        if (first_output_us == 0) {
            first_output_us = ggml_time_us();
        }
        if (starts_extra_line) {
            sequence.finished = true;
            sequence.stopped_for_line_limit = true;
            if (mark_limit_as_invalid) {
                sequence.output += "\n<|gameocr_line_limit|>";
            }
            return;
        }
        if (sequence.generated_tokens >= sequence.predict_length) {
            sequence.finished = true;
            sequence.stopped_for_token_limit = true;
            if (mark_limit_as_invalid) {
                sequence.output += "\n<|gameocr_token_limit|>";
            }
            return;
        }

        sequence.logit_index = resources.batch.size();
        resources.batch.add(
                token,
                sequence.position++,
                sequence.seq_id,
                true);
    };

    auto advance = [&](gameocr_multi_sequence_state & sequence) {
        sample_next(sequence, sequence.logit_index);
        if (!sequence.finished || !callback) return true;
        if (!is_valid_utf8(sequence.output.c_str())) return false;
        // Slot zero is the system prompt. Kotlin indexes the request array from zero.
        return completion.send(sequence.seq_id - 1, sequence.output, sequence.generated_tokens);
    };

    resources.batch.clear();
    for (auto & sequence : sequences) {
        if (!advance(sequence)) return nullptr;
    }

    while (resources.batch.size() > 0) {
        const int64_t decode_started_us = ggml_time_us();
        if (llama_process(g_context, LLAMA_PROCESS_TYPE_DECODE, resources.batch.get()) != 0) {
            return gameocr_multi_fail("generation_decode", sequence_count);
        }
        generation_decode_us += ggml_time_us() - decode_started_us;
        generation_decode_calls += 1;

        resources.batch.clear();
        for (auto & sequence : sequences) {
            if (!sequence.finished) {
                if (!advance(sequence)) return nullptr;
            }
        }
    }

    const int64_t finished_us = ggml_time_us();
    std::vector<int> generated_per_sequence;
    generated_per_sequence.reserve(sequence_count);
    int line_limit_stops = 0;
    int token_limit_stops = 0;
    for (const auto & sequence : sequences) {
        generated_per_sequence.push_back(sequence.generated_tokens);
        line_limit_stops += sequence.stopped_for_line_limit ? 1 : 0;
        token_limit_stops += sequence.stopped_for_token_limit ? 1 : 0;
        if (!is_valid_utf8(sequence.output.c_str())) {
            return gameocr_multi_fail("invalid_output_utf8", sequence_count);
        }
    }

    LOGi(
            "MULTI STATS sequences=%d promptTokens=%d decodedPromptTokens=%d sharedPrefixTokens=%zu "
            "generatedTokens=%d perSequence=%s lineLimitStops=%d tokenLimitStops=%d "
            "initMs=%.1f prefillMs=%.1f firstTokenMs=%.1f decodeMs=%.1f "
            "decodeCalls=%d totalMs=%.1f",
            sequence_count,
            original_prompt_tokens,
            decoded_prompt_tokens,
            shared_prefix_tokens,
            total_generated_tokens,
            join(generated_per_sequence, ",").c_str(),
            line_limit_stops,
            token_limit_stops,
            (prefill_started_us - total_started_us) / 1000.0,
            (prefill_finished_us - prefill_started_us) / 1000.0,
            first_output_us == 0 ? -1.0 : (first_output_us - total_started_us) / 1000.0,
            generation_decode_us / 1000.0,
            generation_decode_calls,
            (finished_us - total_started_us) / 1000.0);

    gameocr_last_multi_metrics = {
            (prefill_started_us - total_started_us) / 1000.0,
            (prefill_finished_us - prefill_started_us) / 1000.0,
            generation_decode_us / 1000.0,
            (finished_us - total_started_us) / 1000.0,
            static_cast<jdouble>(decoded_prompt_tokens),
            static_cast<jdouble>(total_generated_tokens),
    };
    gameocr_last_multi_metrics_valid = true;

    auto * string_class = env->FindClass("java/lang/String");
    if (string_class == nullptr) {
        return gameocr_multi_fail("string_class", sequence_count);
    }
    jobjectArray outputs = env->NewObjectArray(sequence_count, string_class, nullptr);
    env->DeleteLocalRef(string_class);
    if (outputs == nullptr) {
        return gameocr_multi_fail("output_array", sequence_count);
    }

    for (int index = 0; index < sequence_count; ++index) {
        jstring output = env->NewStringUTF(sequences[index].output.c_str());
        if (output == nullptr) {
            return gameocr_multi_fail("output_string", sequence_count);
        }
        env->SetObjectArrayElement(outputs, index, output);
        env->DeleteLocalRef(output);
    }
    return outputs;
}

extern "C"
JNIEXPORT jdoubleArray JNICALL
Java_com_gameocr_app_llm_LlamaMultiSequence_lastMetricsNative(
        JNIEnv * env,
        jobject /*unused*/) {
    if (!gameocr_last_multi_metrics_valid) {
        return nullptr;
    }
    auto * result = env->NewDoubleArray(GAMEOCR_MULTI_METRICS_FIELD_COUNT);
    if (result == nullptr) {
        return nullptr;
    }
    env->SetDoubleArrayRegion(
            result,
            0,
            GAMEOCR_MULTI_METRICS_FIELD_COUNT,
            gameocr_last_multi_metrics.data());
    return env->ExceptionCheck() ? nullptr : result;
}
