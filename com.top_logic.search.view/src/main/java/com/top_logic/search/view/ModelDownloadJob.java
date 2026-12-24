/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import java.util.List;
import java.util.concurrent.CancellationException;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.job.JobBody;
import com.top_logic.layout.view.job.JobMonitor;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.embed.DownloadProgress;
import com.top_logic.search.embed.ModelDownloader;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link JobBody} downloading the model files of the embedder the search index selects, see
 * {@link SearchIndexService#downloadModel(DownloadProgress)}.
 *
 * <p>
 * The job names the file it downloads and the megabytes that have arrived of it, and shows its
 * progress, indeterminate while the server does not tell the size. The embedder is not created by the job: the service creates it when it is
 * restarted, which the command does after the job has ended. Used as
 * <code>&lt;start-job job="job" cancelable="true"&gt;&lt;body class="com.top_logic.search.view.ModelDownloadJob"/&gt;&lt;/start-job&gt;</code>;
 * the job takes no arguments.
 * </p>
 *
 * <p>
 * A cancel ends the download after the block it is reading, and a cancel while the server has not
 * answered yet once it answers: the file being downloaded is deleted, the files installed before
 * stay. The download runs outside any interruptible section of the job, since it writes its files
 * through channels that an interrupt would close.
 * </p>
 */
public class ModelDownloadJob implements JobBody {

	/**
	 * Creates the job body; it has no configuration.
	 */
	public ModelDownloadJob() {
		// No configuration.
	}

	/**
	 * Downloads the model files that are not installed.
	 *
	 * @return What the user reads when the download has ended: where the files are installed.
	 * @throws TopLogicException
	 *         When the search index is not active, its selected embedder reads no model files, a
	 *         file cannot be downloaded or has another checksum, or the search index stopped
	 *         during the download.
	 */
	@Override
	public ResKey run(JobMonitor job, List<Object> arguments) throws InterruptedException {
		SearchIndexService service = SearchIndexService.activeInstance();
		String embedder = service.getConfig().getEmbedder();
		ModelDownloader downloader = service.modelDownloader();
		if (downloader == null) {
			throw new TopLogicException(I18NConstants.ERROR_NO_MODEL_FILES__EMBEDDER.fill(embedder));
		}
		job.indeterminate();
		try {
			service.downloadModel(new MonitorProgress(job));
		} catch (CancellationException ex) {
			// A cancel of the job ends the download through the monitor; this is the stop of the service.
			throw new TopLogicException(I18NConstants.ERROR_DOWNLOAD_STOPPED, ex);
		}
		return I18NConstants.MODEL_INSTALLED__EMBEDDER_DIR.fill(embedder, downloader.dir().toString());
	}

	/**
	 * {@link DownloadProgress} reporting to a {@link JobMonitor}.
	 *
	 * <p>
	 * Every report asks the monitor about a cancel of the job, which ends the download with the
	 * monitor's exception.
	 * </p>
	 */
	static final class MonitorProgress implements DownloadProgress {

		/** The bytes of a megabyte, the unit of the message. */
		static final long MEGABYTE = 1_000_000;

		private final JobMonitor _job;

		private String _file;

		private long _megabytes = -1;

		/**
		 * Creates a {@link MonitorProgress}.
		 *
		 * @param job
		 *        The monitor to report to.
		 */
		MonitorProgress(JobMonitor job) {
			_job = job;
		}

		@Override
		public void progress(String file, long done, long total) {
			long megabytes = done / MEGABYTE;
			if (!file.equals(_file) || megabytes != _megabytes) {
				// A new message once per megabyte; the job publishes at most one state per update-interval.
				_file = file;
				_megabytes = megabytes;
				_job.message(total > 0
					? I18NConstants.DOWNLOADING_MODEL_FILE__FILE_DONE_TOTAL.fill(file, megabytes, megabytes(total))
					: I18NConstants.DOWNLOADING_MODEL_FILE__FILE_DONE.fill(file, megabytes));
			}
			if (total > 0) {
				_job.progress(Math.min(done, total), total);
			} else {
				_job.indeterminate();
			}
		}

		/**
		 * The given size in whole megabytes, rounded up, so that a file is never announced as
		 * smaller than the bytes that arrive.
		 */
		private static long megabytes(long bytes) {
			return (bytes + MEGABYTE - 1) / MEGABYTE;
		}

		@Override
		public boolean isCancelled() {
			_job.checkCancelled();
			return false;
		}
	}

}
