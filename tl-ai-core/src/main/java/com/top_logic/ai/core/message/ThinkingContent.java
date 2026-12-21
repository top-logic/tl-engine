/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import java.util.Objects;

/**
 * An extended thinking block from the LLM.
 *
 * <p>Anthropic models emit these when extended thinking is enabled. <code>OpenAI</code> reasoning
 * models emit them when reasoning summaries are configured. Kept separate from
 * {@link TextContent} so the agent loop can stream them differently (via
 * {@code onThinkingDelta}) and exclude them from tool result context.</p>
 *
 * @param text the thinking/summary text
 * @param continuityToken opaque provider token for multi-turn thinking continuity
 *        (Anthropic's signature, <code>OpenAI</code>'s encrypted_content); may be {@code null}
 * @param provider catalog ID of the provider that produced this block (e.g. {@code "anthropic"}),
 *        or {@code null} when it is not known. A continuity token only means something to the
 *        provider that minted it: replaying an Anthropic signature to <code>OpenAI</code>, or a
 *        block whose origin is unknown to anyone, is what makes a conversation unusable after a
 *        model switch. Read by
 *        {@link com.top_logic.ai.core.provider.MessageHistorySanitizer}.
 * @param prefixFingerprint
 *        {@link com.top_logic.ai.core.provider.PrefixFingerprint} of the request this block answers,
 *        or {@code null} when it is not known. Anthropic binds the signature of a block to everything
 *        that precedes it, so the block is given back only behind the same prefix.
 * @param redacted
 *        Whether the provider keeps the reasoning of this block to itself (Anthropic's
 *        {@code redacted_thinking}): the {@link #text()} is empty, and the {@link #continuityToken()} is
 *        the whole content, which only the provider can read. Such a block is never shown, but belongs
 *        to the answer like any other.
 *
 * @see ContentPart
 */
public record ThinkingContent(String text, String continuityToken, String provider, String prefixFingerprint,
		boolean redacted) implements ContentPart {

	/**
	 * Creates a {@link ThinkingContent}.
	 */
	public ThinkingContent {
		Objects.requireNonNull(text, "Text must not be null.");
	}

	/** A thinking block whose origin is not recorded. */
	public ThinkingContent(String text, String continuityToken) {
		this(text, continuityToken, null);
	}

	/** A thinking block that is not stamped with the request it answers. */
	public ThinkingContent(String text, String continuityToken, String provider) {
		this(text, continuityToken, provider, null);
	}

	/** A thinking block the model wrote as readable text. */
	public ThinkingContent(String text, String continuityToken, String provider, String prefixFingerprint) {
		this(text, continuityToken, provider, prefixFingerprint, false);
	}

	/**
	 * A {@link #redacted() redacted} thinking block.
	 *
	 * @param data
	 *        The opaque content of the block, its {@link #continuityToken()}.
	 * @param provider
	 *        See {@link #provider()}.
	 */
	public static ThinkingContent ofRedacted(String data, String provider) {
		return new ThinkingContent("", data, provider, null, true);
	}

	/**
	 * This block, stamped with the fingerprint of the request it answers.
	 *
	 * @see #prefixFingerprint()
	 */
	public ThinkingContent withPrefixFingerprint(String fingerprint) {
		return new ThinkingContent(text, continuityToken, provider, fingerprint, redacted);
	}

	/** Names the block without its {@link #continuityToken()}, which does not belong into a log. */
	@Override
	public String toString() {
		return "ThinkingContent[" + (redacted ? "redacted" : "text=" + text) + ", provider=" + provider + "]";
	}
}
