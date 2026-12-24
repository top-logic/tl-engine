/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.basic.credential.HttpClientRegistry;
import com.top_logic.search.embed.ModelDownloader;
import com.top_logic.search.embed.TestModelDownloader;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.tool.execution.ExecutableState;

/**
 * Test of {@link ModelFilesMissing}.
 */
public class TestModelFilesMissing extends TestCase {

	private static final byte[] CONTENT = "the weights of a model".getBytes(StandardCharsets.UTF_8);

	private Path _dir;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = IndexFixture.tempDir("tl-search-view-model-files");
	}

	@Override
	protected void tearDown() throws Exception {
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/** An embedder without model files offers no download. */
	public void testNoModelFiles() {
		assertTrue(ModelFilesMissing.state(null).isHidden());
	}

	/** Missing files are downloaded. */
	public void testMissing() {
		assertTrue(ModelFilesMissing.state(downloader()).isExecutable());
	}

	/** A file with another checksum is downloaded again. */
	public void testMismatch() throws Exception {
		Files.write(_dir.resolve("model.bin"), "other weights".getBytes(StandardCharsets.UTF_8));
		assertTrue(ModelFilesMissing.state(downloader()).isExecutable());
	}

	/** Installed files are not downloaded again, and the command says why. */
	public void testInstalled() throws Exception {
		Files.write(_dir.resolve("model.bin"), CONTENT);
		ExecutableState state = ModelFilesMissing.state(downloader());
		assertTrue("The command stays visible, disabled.", state.isDisabled());
		assertEquals(I18NConstants.MODEL_FILES_INSTALLED, state.getI18NReasonKey());
	}

	private ModelDownloader downloader() {
		return new ModelDownloader(_dir, List.of(TestModelDownloader.modelFile("model.bin",
			"http://127.0.0.1:1/model.bin", TestModelDownloader.sha256(CONTENT))), HttpClientRegistry.weak());
	}

}
