/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import java.util.List;

import junit.framework.TestCase;

import com.top_logic.basic.AbortExecutionException;

/**
 * Test of the progress {@link ModelDownloadJob} reports to its job.
 */
public class TestModelDownloadJob extends TestCase {

	/**
	 * The job names each file with the megabytes that have arrived and follows its bytes,
	 * indeterminate while the size is unknown.
	 */
	public void testProgress() {
		RecordingMonitor job = new RecordingMonitor();
		ModelDownloadJob.MonitorProgress progress = new ModelDownloadJob.MonitorProgress(job);
		long mb = ModelDownloadJob.MonitorProgress.MEGABYTE;

		progress.progress("model.onnx", 0, 2 * mb + 1);
		progress.progress("model.onnx", mb / 2, 2 * mb + 1);
		progress.progress("model.onnx", mb, 2 * mb + 1);
		progress.progress("model.onnx", 2 * mb + 1, 2 * mb + 1);
		progress.progress("tokenizer.json", 0, -1);
		progress.progress("tokenizer.json", 50, -1);

		assertEquals("A new message per file and megabyte, the size rounded up.", List.of(
			I18NConstants.DOWNLOADING_MODEL_FILE__FILE_DONE_TOTAL.fill("model.onnx", 0L, 3L),
			I18NConstants.DOWNLOADING_MODEL_FILE__FILE_DONE_TOTAL.fill("model.onnx", 1L, 3L),
			I18NConstants.DOWNLOADING_MODEL_FILE__FILE_DONE_TOTAL.fill("model.onnx", 2L, 3L),
			I18NConstants.DOWNLOADING_MODEL_FILE__FILE_DONE.fill("tokenizer.json", 0L)), job._messages);
		assertEquals(List.of("0/" + (2 * mb + 1), mb / 2 + "/" + (2 * mb + 1), mb + "/" + (2 * mb + 1),
			(2 * mb + 1) + "/" + (2 * mb + 1), "?", "?"), job._progress);
		assertFalse(progress.isCancelled());
	}

	/**
	 * A cancel of the job ends the download with the cancel of the job.
	 */
	public void testCancel() {
		RecordingMonitor job = new RecordingMonitor();
		ModelDownloadJob.MonitorProgress progress = new ModelDownloadJob.MonitorProgress(job);
		job._cancelled = true;
		try {
			progress.isCancelled();
			fail("The cancel of the job ends the download.");
		} catch (AbortExecutionException ex) {
			// Expected.
		}
		try {
			progress.progress("model.onnx", 100, 200);
			fail("The cancel of the job ends the download.");
		} catch (AbortExecutionException ex) {
			// Expected.
		}
	}

}
