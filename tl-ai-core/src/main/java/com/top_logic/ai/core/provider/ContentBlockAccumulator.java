/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.core.message.ToolCall;

/**
 * Accumulates streaming content blocks from an LLM and assembles them into {@link ContentPart}
 * instances.
 *
 * <p>Blocks are registered by index via {@link #addBlock} and then populated incrementally
 * through {@link #appendText}, {@link #appendArguments}, and {@link #setArguments}. Once the
 * stream is complete, {@link #buildContentParts} converts all accumulated blocks to the
 * appropriate {@link ContentPart} subtypes.</p>
 *
 * <p>A provider whose protocol numbers the blocks itself and sends blocks that are not streamed to
 * the reader opens each streamed block with {@link #openBlock} under the index of the protocol
 * instead. The accumulator then assigns the content index - consecutive over the streamed blocks, as
 * {@link StreamEvent}s require - and {@link #contentIndex(int)} translates the protocol's index of a
 * later delta; any other block has none. Redacted thinking is such a block: {@link #addRedacted}
 * gives it its place in the response without a content index.</p>
 *
 * <p>Supports the following block types across providers:</p>
 * <ul>
 *   <li>{@code text} / {@code message} — {@link TextContent} (omitted if empty)</li>
 *   <li>{@code thinking} / {@code reasoning} — {@link ThinkingContent} (omitted if empty)</li>
 *   <li>{@code redacted_thinking} — {@link ThinkingContent#redacted() redacted}
 *       {@link ThinkingContent}</li>
 *   <li>{@code tool_use} / {@code function_call} — {@link ToolCall}</li>
 * </ul>
 *
 * <p>Not thread-safe — intended for single-stream use within a provider's
 * {@code processStream} method.</p>
 */
public class ContentBlockAccumulator {

	private static final String REDACTED_THINKING = "redacted_thinking";

	/**
	 * The blocks in their order, by content index. A block without content index has a negative key.
	 */
	private final LinkedHashMap<Integer, Block> _blocks = new LinkedHashMap<>();

	/** The content index of each block opened by {@link #openBlock}, by its index in the protocol. */
	private final Map<Integer, Integer> _contentIndices = new HashMap<>();

	/**
	 * Registers a block the protocol announced under the given index, at the next content index.
	 *
	 * @param wireIndex
	 *        The index of the block in the streaming protocol.
	 * @param type
	 *        The block type, see {@link #addBlock(int, String, String, String)}.
	 * @param id
	 *        The tool call id; may be {@code null} for non-tool blocks.
	 * @param name
	 *        The tool name; may be {@code null} for non-tool blocks.
	 * @return The content index of the block, to be used for its {@link StreamEvent}s and for the
	 *         other methods of this accumulator.
	 */
	public int openBlock(int wireIndex, String type, String id, String name) {
		int index = _contentIndices.size();
		_contentIndices.put(Integer.valueOf(wireIndex), Integer.valueOf(index));
		addBlock(index, type, id, name);
		return index;
	}

	/**
	 * The content index of the block the protocol announced under the given index.
	 *
	 * @param wireIndex
	 *        The index of the block in the streaming protocol.
	 * @return The index {@link #openBlock} assigned, <code>null</code> if no block was opened
	 *         under that index (a block that is not streamed to the reader).
	 */
	public Integer contentIndex(int wireIndex) {
		return _contentIndices.get(Integer.valueOf(wireIndex));
	}

	/**
	 * Adds a complete block of redacted thinking behind the blocks registered so far.
	 *
	 * <p>
	 * The block has no content index, and no {@link StreamEvent} is sent for it: there is nothing in it
	 * a reader could be shown.
	 * </p>
	 *
	 * @param data
	 *        The opaque content of the block, to be given back to the provider unchanged.
	 */
	public void addRedacted(String data) {
		int key = -1 - _blocks.size();
		addBlock(key, REDACTED_THINKING, null, null);
		setContinuityToken(key, data);
	}

	/**
	 * Registers a new block at the given index.
	 *
	 * @param index
	 *        The block index (from the streaming protocol).
	 * @param type
	 *        The block type (e.g. {@code "text"}, {@code "tool_use"}, {@code "thinking"}).
	 * @param id
	 *        The tool call id; may be {@code null} for non-tool blocks.
	 * @param name
	 *        The tool name; may be {@code null} for non-tool blocks.
	 */
	public void addBlock(int index, String type, String id, String name) {
		Block block = new Block(type);
		block._id = id;
		block._name = name;
		_blocks.put(index, block);
	}

	/**
	 * Appends a text fragment to the block at the given index.
	 *
	 * <p>Used for {@code text}, {@code thinking}, {@code message}, and {@code reasoning} blocks.</p>
	 *
	 * @param index
	 *        The block index.
	 * @param text
	 *        The text fragment to append; ignored if blank.
	 */
	public void appendText(int index, String text) {
		Block block = _blocks.get(index);
		if (block != null && text != null) {
			block._text.append(text);
		}
	}

	/**
	 * Appends a JSON argument fragment to the block at the given index.
	 *
	 * <p>Used for tool blocks receiving partial JSON deltas.</p>
	 *
	 * @param index
	 *        The block index.
	 * @param json
	 *        The JSON fragment to append; ignored if null.
	 */
	public void appendArguments(int index, String json) {
		Block block = _blocks.get(index);
		if (block != null && json != null) {
			block._arguments.append(json);
		}
	}

	/**
	 * Replaces the accumulated arguments of the block at the given index with a final value.
	 *
	 * <p>Some providers emit a {@code done} event with the complete argument string; this method
	 * discards any previously appended fragments and stores the authoritative value instead.</p>
	 *
	 * @param index
	 *        The block index.
	 * @param json
	 *        The final JSON arguments string.
	 */
	public void setArguments(int index, String json) {
		Block block = _blocks.get(index);
		if (block != null && json != null) {
			block._arguments.setLength(0);
			block._arguments.append(json);
		}
	}

	/**
	 * Returns the type string of the block at the given index, or {@code null} if no block
	 * is registered at that index.
	 *
	 * @param index
	 *        The block index.
	 * @return the block type, or {@code null}.
	 */
	public String getBlockType(int index) {
		Block block = _blocks.get(index);
		return block != null ? block._type : null;
	}

	/**
	 * Sets the continuity token on the block at the given index.
	 *
	 * <p>Used for Anthropic's {@code signature} and <code>OpenAI</code>'s {@code encrypted_content},
	 * which must be passed back in subsequent turns for multi-turn thinking continuity.</p>
	 *
	 * @param index
	 *        The block index.
	 * @param token
	 *        The opaque continuity token; ignored if null.
	 */
	public void setContinuityToken(int index, String token) {
		Block block = _blocks.get(index);
		if (block != null && token != null) {
			block._continuityToken = token;
		}
	}

	/**
	 * Assembles all accumulated blocks into a list of {@link ContentPart} instances.
	 *
	 * <p>Insertion order is preserved. Empty text and thinking blocks are omitted.</p>
	 *
	 * @return an ordered list of content parts; never {@code null}.
	 */
	public List<ContentPart> buildContentParts() {
		return buildContentParts(null);
	}

	/**
	 * The accumulated blocks as content parts, recording which provider produced the thinking.
	 *
	 * <p>
	 * A thinking block's continuity token only means something to the provider that minted it, so
	 * replaying it anywhere else breaks the request. Recording the origin here is what lets
	 * {@link com.top_logic.ai.core.provider.MessageHistorySanitizer} drop a block a later model
	 * cannot accept instead of failing the conversation.
	 * </p>
	 *
	 * @param providerId
	 *        catalog ID of the provider being read, or {@code null} when it is not known
	 */
	public List<ContentPart> buildContentParts(String providerId) {
		List<ContentPart> parts = new ArrayList<>(_blocks.size());
		for (Block block : _blocks.values()) {
			switch (block._type) {
				case "text", "message" -> {
					String text = block._text.toString();
					if (!text.isEmpty()) {
						parts.add(new TextContent(text));
					}
				}
				case "thinking", "reasoning" -> {
					String text = block._text.toString();
					if (!text.isEmpty() || block._continuityToken != null) {
						parts.add(new ThinkingContent(
							text.isEmpty() ? "" : text,
							block._continuityToken,
							providerId));
					}
				}
				case REDACTED_THINKING -> parts.add(ThinkingContent.ofRedacted(block._continuityToken, providerId));
				case "tool_use", "function_call" -> {
					parts.add(new ToolCall(block._id, block._name, block._arguments.toString()));
				}
				default -> {
					// Unknown block type — skip.
				}
			}
		}
		return parts;
	}

	// --- Internal state ---

	private static final class Block {
		final String _type;

		final StringBuilder _text = new StringBuilder();

		String _id;

		String _name;

		final StringBuilder _arguments = new StringBuilder();

		String _continuityToken;

		Block(String type) {
			_type = type;
		}
	}
}
