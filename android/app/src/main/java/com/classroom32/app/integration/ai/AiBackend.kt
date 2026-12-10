package com.classroom32.app.integration.ai

/**
 * The registry of AI providers. Nothing is sent until the user chooses a provider, adds a key and agrees on the consent screen.
 * To add a provider: write a class that implements AiProvider and add one line here.
 */
fun aiProviders(): List<AiProvider> = listOf(
    OpenAiCompatibleProvider(
        id = "openai", displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1", defaultModel = "gpt-4o-mini",
        aliases = listOf("chatgpt", "gpt")
    ),
    ClaudeProvider(),
    GeminiProvider(),
    OpenAiCompatibleProvider(
        id = "groq", displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1", defaultModel = "llama-3.1-8b-instant"
    ),
    OpenAiCompatibleProvider(
        id = "custom", displayName = "Custom (OpenAI-compatible)",
        defaultBaseUrl = "", defaultModel = "",
        aliases = listOf("openrouter", "together", "deepseek", "mistral", "ollama", "lmstudio"),
        needsBaseUrl = true
    )
)
