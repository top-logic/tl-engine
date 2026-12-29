/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.Base64;
import java.util.List;

import junit.framework.Test;

import com.top_logic.ai.chat.view.AbstractChatFilesTest;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.FileContent;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.session.Part;

/**
 * What the model is given of the files of a message: the content of the types a provider carries, the
 * description of any other - the same when the message is sent and when its conversation is loaded
 * again.
 */
public class TestChatAttachmentContent extends AbstractChatFilesTest {

	private static final byte[] BMP = { 'B', 'M', 0, 0 };

	/** Images and PDF documents go with their content, other files with their description. */
	public void testContentByType() throws Exception {
		attach("shot.png", "image/png", PNG);
		attach("invoice.pdf", "application/pdf", PDF);
		attach("scan.bmp", "image/bmp", BMP);
		attachCsv("data.csv");
		send("Look");

		List<Part.FilePart> files = filesOf(0);
		assertEquals(List.of(new TextContent("Look"),
			new ImageContent("data:image/png;base64," + base64(PNG), "image/png", "shot.png", files.get(0).fileId()),
			new PdfContent(base64(PDF), "application/pdf", "invoice.pdf", files.get(1).fileId()),
			new FileContent(files.get(2).fileId(), "scan.bmp", "image/bmp", BMP.length),
			new FileContent(files.get(3).fileId(), "data.csv", "text/csv", CSV.length)),
			lastRequest().get(0));
	}

	/** {@code image/jpg} is a spelling no provider takes, so the model is given the canonical one. */
	public void testJpgSpellingIsNormalized() throws Exception {
		byte[] jpeg = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0 };
		attach("photo.jpg", "image/jpg", jpeg);
		send("Look");

		assertEquals("image/jpeg", filesOf(0).get(0).mediaType());
		ImageContent image = (ImageContent) lastRequest().get(0).get(1);
		assertEquals("image/jpeg", image.mediaType());
		assertEquals("data:image/jpeg;base64," + base64(jpeg), image.url());
	}

	/** A file sent without a text goes with the text saying so, because a provider takes no empty one. */
	public void testFileWithoutText() throws Exception {
		attach("invoice.pdf", "application/pdf", PDF);
		send("");

		assertEquals(List.of("invoice.pdf"), stored());
		List<ContentPart> content = lastRequest().get(0);
		assertEquals(content.toString(), 2, content.size());
		assertEquals(new TextContent(UserMessage.ATTACHMENTS_ONLY), content.get(0));
		assertEquals("invoice.pdf", ((PdfContent) content.get(1)).name());
	}

	/** A conversation loaded again gives the model what it was given when the messages were sent. */
	public void testReloadedConversationGivesTheSameContent() throws Exception {
		attach("shot.png", "image/png", PNG);
		attach("invoice.pdf", "application/pdf", PDF);
		attachCsv("data.csv");
		send("Look");
		attachCsv("other.csv");
		send("");
		List<List<ContentPart>> live = List.of(lastRequest().get(0), lastRequest().get(1));

		reload();
		send("Next");

		assertEquals(List.of(live.get(0), live.get(1), List.of(new TextContent("Next"))), lastRequest());
	}

	private static String base64(byte[] content) {
		return Base64.getEncoder().encodeToString(content);
	}

	/** The suite, on the services a chat request and its run pass through. */
	public static Test suite() {
		return suite(TestChatAttachmentContent.class);
	}
}
