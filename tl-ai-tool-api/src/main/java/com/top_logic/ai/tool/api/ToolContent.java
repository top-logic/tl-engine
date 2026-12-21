/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.tool.api;

import java.util.Objects;

/**
 * A piece of content a tool hands back to the model as part of its {@link ToolResult}.
 *
 * <p>
 * Deliberately smaller than the conversation-level content vocabulary of {@code tl-ai-core}: a tool
 * produces text, images, documents and references to tools, never tool calls or thinking blocks. The
 * request builders map these to whatever the target provider accepts inside a tool result.
 * </p>
 *
 * @see ToolResult#content()
 */
public sealed interface ToolContent
		permits ToolContent.Text, ToolContent.Image, ToolContent.Document, ToolContent.ToolReference {

	/**
	 * Text the model reads.
	 *
	 * @param text
	 *        The text, never {@code null}.
	 */
	record Text(String text) implements ToolContent {

		/** */
		public Text {
			Objects.requireNonNull(text, "Text must not be null.");
		}
	}

	/**
	 * A raster image the model looks at.
	 *
	 * @param data
	 *        Base64-encoded image bytes, without any {@code data:} URI prefix.
	 * @param mediaType
	 *        The image's media type, e.g. {@code "image/png"}.
	 */
	record Image(String data, String mediaType) implements ToolContent {

		/** */
		public Image {
			Objects.requireNonNull(data, "Image data must not be null.");
			Objects.requireNonNull(mediaType, "Media type must not be null.");
			if (data.isEmpty()) {
				throw new IllegalArgumentException("Image data must not be empty.");
			}
		}
	}

	/**
	 * A document the model reads, currently always a PDF.
	 *
	 * @param data
	 *        Base64-encoded document bytes, without any {@code data:} URI prefix.
	 * @param mediaType
	 *        The document's media type; defaults to {@code "application/pdf"} when {@code null}.
	 */
	record Document(String data, String mediaType) implements ToolContent {

		/** */
		public Document {
			Objects.requireNonNull(data, "Document data must not be null.");
			if (data.isEmpty()) {
				throw new IllegalArgumentException("Document data must not be empty.");
			}
			if (mediaType == null) {
				mediaType = "application/pdf";
			}
		}
	}

	/**
	 * Names a tool this result makes available to the model.
	 *
	 * <p>
	 * A provider that holds back the definitions of tools until they are needed shows the model the
	 * definition at this position; for every other provider the reference has no effect. The text of
	 * the result must therefore name the tool as well.
	 * </p>
	 *
	 * @param toolName
	 *        The name of the tool, as the model calls it.
	 */
	record ToolReference(String toolName) implements ToolContent {

		/** */
		public ToolReference {
			Objects.requireNonNull(toolName, "Tool name must not be null.");
			if (toolName.isEmpty()) {
				throw new IllegalArgumentException("Tool name must not be empty.");
			}
		}
	}
}
