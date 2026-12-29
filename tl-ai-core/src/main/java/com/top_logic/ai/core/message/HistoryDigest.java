/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Running SHA-256 digest of a message history.
 *
 * <p>
 * Covers role and content of the messages and never what is regenerated when a history is rebuilt
 * from its stored form: message ids, timestamps, token usage and the reason the model stopped. Tool
 * call ids are covered, they survive storage and pair a call with its result. What else counts is
 * decided by the projection: {@link #recorded(String)} or {@link #sent(String)}.
 * </p>
 *
 * <p>
 * A user of this class stores the {@link #value() values} it computes, so it has a version of its own
 * in its seed, and increments it whenever the projection it uses changes.
 * </p>
 */
public final class HistoryDigest {

	/** The arguments a tool call without arguments is sent with. */
	private static final String NO_ARGUMENTS = "{}";

	/** Whether only what a provider receives is covered, see {@link #sent(String)}. */
	private final boolean _sent;

	private final MessageDigest _digest;

	private HistoryDigest(boolean sent, String seed) {
		_sent = sent;
		try {
			_digest = MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 is required by every Java platform.", ex);
		}
		field(seed);
	}

	/**
	 * Creates the digest of an empty history that covers the conversation as it is recorded, with
	 * everything a stored message says about itself.
	 *
	 * <p>
	 * The {@link ThinkingContent#continuityToken() continuity token} of a thinking block is left out:
	 * it is opaque bookkeeping of the provider and says nothing about what the model was shown.
	 * </p>
	 *
	 * @param seed
	 *        Names the use of the digest and its version, so that values of different uses or versions
	 *        never match.
	 */
	public static HistoryDigest recorded(String seed) {
		return new HistoryDigest(false, seed);
	}

	/**
	 * Creates the digest of an empty history that covers what a provider receives of the
	 * conversation.
	 *
	 * <p>
	 * The {@link ThinkingContent#continuityToken() continuity token} is part of it. Not part of it is
	 * what no request contains: a {@link CompactionMarker}, a {@link SystemMessage} within the history,
	 * and what a {@link ToolState} notes for the agent loop only.
	 * </p>
	 *
	 * @param seed
	 *        See {@link #recorded(String)}.
	 */
	public static HistoryDigest sent(String seed) {
		return new HistoryDigest(true, seed);
	}

	/**
	 * The digest of everything added so far, in lower-case hex. More can be added afterwards.
	 */
	public String value() {
		try {
			return HexFormat.of().formatHex(((MessageDigest) _digest.clone()).digest());
		} catch (CloneNotSupportedException ex) {
			throw new IllegalStateException("The SHA-256 implementation cannot be cloned.", ex);
		}
	}

	/**
	 * Adds the next message of the history.
	 */
	public void message(Message message) {
		if (message instanceof UserMessage user) {
			field("user");
			content(user.content());
		} else if (message instanceof AssistantMessage assistant) {
			field("assistant");
			content(assistant.content());
		} else if (message instanceof ToolResultMessage result) {
			field("tool_result");
			field(result.toolCallId());
			field(result.toolName());
			state(result.state());
		} else if (_sent) {
			// The other kinds of message reach no provider.
			return;
		} else if (message instanceof SystemMessage system) {
			field("system");
			field(system.content());
		} else if (message instanceof CompactionMarker marker) {
			field("compaction_marker");
			field(Integer.toString(marker.messagesSummarized()));
			field(Integer.toString(marker.tokensBefore()));
			field(marker.trigger());
		}
	}

	private void content(List<ContentPart> parts) {
		field(Integer.toString(parts.size()));
		for (ContentPart part : parts) {
			if (part instanceof TextContent text) {
				field("text");
				field(text.text());
			} else if (part instanceof ThinkingContent thinking) {
				field(thinking.redacted() ? "redacted_thinking" : "thinking");
				field(thinking.text());
				if (_sent) {
					field(thinking.continuityToken());
				}
			} else if (part instanceof ToolCall call) {
				field("tool_call");
				field(call.id());
				field(call.name());
				field(_sent && call.arguments().isBlank() ? NO_ARGUMENTS : call.arguments());
			} else if (part instanceof ImageContent image) {
				attachment("image", image.name(), image.fileId());
				field(image.mediaType());
				field(image.url());
			} else if (part instanceof PdfContent pdf) {
				attachment("pdf", pdf.name(), pdf.fileId());
				field(pdf.mediaType());
				field(pdf.data());
			} else if (part instanceof FileContent file) {
				attachment("file", file.name(), file.fileId());
				field(file.mediaType());
				field(Long.toString(file.size()));
			} else if (part instanceof ToolReferenceContent reference) {
				field("tool_reference");
				field(reference.toolName());
			}
		}
	}

	/**
	 * Adds the kind of an attachment, and its file name and the identifier of the stored file if they
	 * are known.
	 *
	 * <p>
	 * An attachment without a name or without an identifier adds nothing about it, so stored digests of
	 * such attachments stay valid. The kind says what follows, so that a name or an identifier cannot be
	 * taken for another field.
	 * </p>
	 */
	private void attachment(String kind, String name, String fileId) {
		if (fileId != null) {
			field("stored_" + kind);
			field(name);
			field(fileId);
		} else if (name == null) {
			field(kind);
		} else {
			field("named_" + kind);
			field(name);
		}
	}

	private void state(ToolState state) {
		if (_sent) {
			sentState(state);
		} else if (state instanceof ToolState.Completed completed) {
			field("completed");
			field(completed.result());
			field(Boolean.toString(completed.compacted()));
			field(completed.summary());
			field(Integer.toString(completed.truncationHint()));
			content(completed.content());
		} else if (state instanceof ToolState.Failed failed) {
			field("failed");
			field(failed.error());
			field(Boolean.toString(failed.synthetic()));
		} else if (state instanceof ToolState.Pending pending) {
			field("pending");
			field(pending.arguments());
		} else if (state instanceof ToolState.Running running) {
			field("running");
			field(running.arguments());
		}
	}

	/**
	 * Adds the outcome of a tool call as the model is given it: the content of the result if it has
	 * any, its text otherwise.
	 */
	private void sentState(ToolState state) {
		if (state instanceof ToolState.Completed completed) {
			field("completed");
			if (completed.content().isEmpty()) {
				field(completed.result());
			} else {
				content(completed.content());
			}
		} else if (state instanceof ToolState.Failed failed) {
			field("failed");
			field(failed.error());
		} else {
			field("unfinished");
		}
	}

	/**
	 * Feeds one value into the digest, length-prefixed so that no regrouping of adjacent
	 * values can produce the same byte stream.
	 *
	 * @param value
	 *        The value, or <code>null</code> for an absent one - which hashes differently
	 *        from the empty string.
	 */
	public void field(String value) {
		if (value == null) {
			_digest.update(new byte[] { (byte) 0xFF });
			return;
		}
		byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
		_digest.update(new byte[] {
			(byte) (bytes.length >>> 24), (byte) (bytes.length >>> 16),
			(byte) (bytes.length >>> 8), (byte) bytes.length });
		_digest.update(bytes);
	}
}
