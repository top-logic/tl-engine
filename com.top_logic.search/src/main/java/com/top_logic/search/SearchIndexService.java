/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.credential.HttpClientRegistry;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.ScriptingCategory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.convert.FormatConverterFactory;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.search.embed.DownloadProgress;
import com.top_logic.search.embed.Embedder;
import com.top_logic.search.embed.ModelDownloader;
import com.top_logic.search.embed.ModelFiles;
import com.top_logic.search.script.SearchScriptFunctions;
import com.top_logic.search.sync.IndexStatus;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * The application's hybrid index: words and meaning of the application's objects, kept in step
 * with the knowledge base, searched under the reader's rights.
 *
 * <p>
 * Which objects the index holds is defined by the model, see
 * {@link com.top_logic.search.content.IndexedClasses}. Without an embedder the index searches
 * words only.
 * </p>
 *
 * <p>
 * An embedder that runs its model in this process reads the model's files from a directory of the
 * server; its configuration describes them as {@link ModelFiles}. When they are missing, the
 * embedder cannot be created. An administrator downloads them, and with
 * {@link SearchIndexConfig#isDownloadModel()} the service does so on its own when it starts and
 * restarts itself afterwards, which creates the embedder.
 * </p>
 *
 * @see #downloadModel(DownloadProgress)
 * @see ModuleUtil#restart(com.top_logic.basic.module.BasicRuntimeModule)
 */
@ServiceDependencies({
	PersistencyLayer.Module.class,
	ModelService.Module.class,
	// The text of uploaded files.
	FormatConverterFactory.Module.class,
	SecretStoreService.Module.class,
	// The labels of the indexed objects.
	LabelProviderService.Module.class,
	// The rights a search answers under, see SearchSecurity#forAccount(Person).
	SecurityConfigurationService.Module.class,
})
@Label("Search index")
@ServiceCategory.Of(ScriptingCategory.class)
public class SearchIndexService extends ConfiguredManagedClass<SearchIndexService.Config<?>> {

	/**
	 * Configuration of the {@link SearchIndexService}.
	 */
	public interface Config<I extends SearchIndexService> extends ConfiguredManagedClass.Config<I>, SearchIndexConfig {
		// Everything is in SearchIndexConfig.
	}

	/**
	 * How long a shutdown waits for a running download to delete its partial file.
	 */
	private static final long DOWNLOAD_STOP_MILLIS = 30_000;

	private final Embedder _embedder;

	private final ResKey _embedderProblem;

	private SearchIndex _index;

	/**
	 * The owner of the HTTP clients of model downloads; closed when the service stops, which aborts
	 * a running download.
	 */
	private final HttpClientRegistry _httpClients = HttpClientRegistry.weak();

	/**
	 * Whether the service is shutting down; a running download stops.
	 */
	private volatile boolean _stopping;

	/**
	 * The download the service started on its own, see {@link SearchIndexConfig#isDownloadModel()}.
	 */
	private Thread _downloadThread;

	/**
	 * Creates the service from configuration.
	 *
	 * <p>
	 * Only the entry of {@link SearchIndexConfig#getEmbedders()} that
	 * {@link SearchIndexConfig#getEmbedder()} names is created. A name that is not there, or an
	 * embedder that cannot be created - an in-process model whose files are not installed, or whose
	 * native library does not load on this system - leaves the index searching words only, and says
	 * why in its status and in the log. The application starts either way.
	 * </p>
	 */
	public SearchIndexService(InstantiationContext context, Config<?> config) {
		super(context, config);
		Embedder embedder = null;
		ResKey problem = null;
		String name = config.getEmbedder();
		if (!StringServices.isEmpty(name)) {
			Embedder.Config<?> embedderConfig = config.getEmbedders().get(name);
			if (embedderConfig == null) {
				String configured = String.join(", ", config.getEmbedders().keySet());
				problem = I18NConstants.ERROR_NO_EMBEDDER__NAME_CONFIGURED.fill(name, configured);
				Logger.error("There is no embedder '" + name + "', the index searches words only. Configured embedders: "
					+ configured + ".", SearchIndexService.class);
			} else {
				try {
					embedder = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(embedderConfig);
				} catch (RuntimeException | LinkageError ex) {
					// A native library that does not load is a LinkageError, not an exception.
					ModelDownloader missing = missingModelFiles(embedderConfig);
					if (missing != null) {
						String dir = missing.dir().toString();
						problem = I18NConstants.ERROR_MODEL_FILES_MISSING__NAME_DIR.fill(name, dir);
						Logger.error("The model files of the embedder '" + name + "' are not installed in " + dir
							+ ", the index searches words only.", SearchIndexService.class);
					} else {
						String cause = ExceptionUtil.reason(ex);
						problem = I18NConstants.ERROR_EMBEDDER_NOT_CREATED__NAME_CAUSE.fill(name, cause);
						Logger.error("The embedder '" + name + "' cannot be created, the index searches words only: "
							+ cause, ex, SearchIndexService.class);
					}
				}
			}
		}
		_embedder = embedder;
		_embedderProblem = problem;
	}

	/**
	 * The downloader of the model files the given embedder configuration describes when they are
	 * not all installed, otherwise <code>null</code>.
	 */
	private ModelDownloader missingModelFiles(Embedder.Config<?> embedderConfig) {
		if (!(embedderConfig instanceof ModelFiles files)) {
			return null;
		}
		ModelDownloader downloader = ModelDownloader.of(files, _httpClients);
		return downloader.isInstalled() ? null : downloader;
	}

	/**
	 * The embedder the index uses, or <code>null</code> for words only. Package-visible for testing.
	 */
	Embedder embedder() {
		return _embedder;
	}

	/**
	 * Why the configured embedder is not used, for the reader of the administration, or
	 * <code>null</code> when it is used.
	 *
	 * @see I18NConstants#ERROR_NO_EMBEDDER__NAME_CONFIGURED
	 * @see I18NConstants#ERROR_MODEL_FILES_MISSING__NAME_DIR
	 * @see I18NConstants#ERROR_EMBEDDER_NOT_CREATED__NAME_CAUSE
	 */
	public ResKey embedderProblem() {
		return _embedderProblem;
	}

	/**
	 * The configuration of the selected embedder, or <code>null</code> when none is selected or the
	 * name is not configured.
	 */
	public Embedder.Config<?> embedderConfig() {
		String name = getConfig().getEmbedder();
		if (StringServices.isEmpty(name)) {
			return null;
		}
		return getConfig().getEmbedders().get(name);
	}

	/**
	 * The files of the model of the selected embedder, or <code>null</code> when it reads no model
	 * files.
	 */
	public ModelFiles modelFiles() {
		return embedderConfig() instanceof ModelFiles files ? files : null;
	}

	/**
	 * The downloader of the {@link #modelFiles() model files} of the selected embedder, or
	 * <code>null</code> when it reads no model files.
	 *
	 * <p>
	 * Its {@link ModelDownloader#check()} tells which files are installed. Download them with
	 * {@link #downloadModel(DownloadProgress)}, which stops with the service.
	 * </p>
	 */
	public ModelDownloader modelDownloader() {
		ModelFiles files = modelFiles();
		return files == null ? null : ModelDownloader.of(files, _httpClients);
	}

	/**
	 * Downloads the {@link #modelFiles() model files} of the selected embedder that are not
	 * installed, in the calling thread.
	 *
	 * <p>
	 * The embedder is not created by this call: it is created when the service is restarted. A
	 * shutdown of the service stops the download.
	 * </p>
	 *
	 * @param progress
	 *        Receives the progress and is asked whether to stop.
	 * @return Whether a file was installed; <code>false</code> also when the selected embedder reads
	 *         no model files.
	 * @throws com.top_logic.util.error.TopLogicException
	 *         When a file cannot be downloaded or has another checksum.
	 * @throws CancellationException
	 *         When the given progress cancelled the download, or the service is shutting down.
	 * @throws InterruptedException
	 *         When the calling thread was interrupted.
	 *
	 * @see ModelDownloader#download(DownloadProgress)
	 */
	public boolean downloadModel(DownloadProgress progress) throws InterruptedException {
		ModelDownloader downloader = modelDownloader();
		if (downloader == null) {
			return false;
		}
		return downloader.download(new DownloadProgress() {
			@Override
			public void progress(String file, long done, long total) {
				progress.progress(file, done, total);
			}

			@Override
			public boolean isCancelled() {
				return _stopping || progress.isCancelled();
			}
		});
	}

	@Override
	protected void startUp() {
		super.startUp();
		try {
			_index = startIndex();
		} catch (RuntimeException | Error ex) {
			// The service is not shut down after a failed start, and a restart creates a new embedder.
			closeEmbedder();
			throw ex;
		}
		if (getConfig().isDownloadModel() && modelFiles() != null) {
			Thread thread = new Thread(this::downloadInBackground, "tl-search model download");
			thread.setDaemon(true);
			thread.setPriority(Thread.MIN_PRIORITY);
			_downloadThread = thread;
			thread.start();
		}
	}

	/**
	 * The download the service started on its own, or <code>null</code>. Package-visible for
	 * testing.
	 */
	Thread downloadThread() {
		return _downloadThread;
	}

	private void downloadInBackground() {
		String name = getConfig().getEmbedder();
		try {
			ModelDownloader downloader = modelDownloader();
			if (downloader.isInstalled()) {
				return;
			}
			Logger.info("Downloading the model files of the embedder '" + name + "' into " + downloader.dir() + ".",
				SearchIndexService.class);
			if (downloadModel(DownloadProgress.NONE)) {
				Logger.info("Downloaded the model files of the embedder '" + name + "', restarting the search index.",
					SearchIndexService.class);
				restartAfterDownload();
			}
		} catch (InterruptedException | CancellationException ex) {
			Logger.info("The download of the model files of the embedder '" + name + "' was stopped.",
				SearchIndexService.class);
		} catch (RuntimeException ex) {
			if (_stopping) {
				Logger.info("The download of the model files of the embedder '" + name
					+ "' was stopped with the search index: " + ExceptionUtil.reason(ex), SearchIndexService.class);
			} else {
				Logger.error("The download of the model files of the embedder '" + name
					+ "' failed, the index searches words only.", ex, SearchIndexService.class);
			}
		}
	}

	/**
	 * Restarts the service through the module system after the download it started on its own, so
	 * that a new instance creates the embedder. Package-visible for testing.
	 */
	void restartAfterDownload() {
		if (_stopping || !Module.INSTANCE.isActive() || Module.INSTANCE.getImplementationInstance() != this) {
			return;
		}
		ThreadContext.inSystemContext(SearchIndexService.class, () -> {
			try {
				ModuleUtil.INSTANCE.restart(Module.INSTANCE);
			} catch (RestartException ex) {
				Logger.error("The search index cannot be restarted after the download of its model files.", ex,
					SearchIndexService.class);
			}
		});
	}

	private SearchIndex startIndex() {
		Path root = Path.of(AliasManager.getInstance().replace(getConfig().getLocation()));
		SearchIndex index = new SearchIndex(getConfig(), _embedder,
			root, PersistencyLayer.getKnowledgeBase());
		try {
			index.start();
		} catch (IOException | RuntimeException ex) {
			throw new RuntimeException("Cannot open the search index in " + root + ": " + ex.getMessage(), ex);
		}
		return index;
	}

	@Override
	protected void shutDown() {
		SearchIndex index = _index;
		_index = null;
		// Each step runs also when one before it fails.
		try {
			stopDownload();
			if (index != null) {
				stopIndex(index);
			}
		} finally {
			try {
				closeEmbedder();
			} finally {
				super.shutDown();
			}
		}
	}

	/**
	 * Stops a running download, which deletes its partial file.
	 *
	 * <p>
	 * The download thread itself shuts the service down when it restarts it; it does not wait for
	 * itself.
	 * </p>
	 */
	private void stopDownload() {
		_stopping = true;
		_httpClients.close();
		Thread thread = _downloadThread;
		_downloadThread = null;
		if (thread != null && thread != Thread.currentThread()) {
			try {
				thread.join(DOWNLOAD_STOP_MILLIS);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
			if (thread.isAlive()) {
				Logger.warn("The download of the model files did not stop within " + DOWNLOAD_STOP_MILLIS + " ms.",
					SearchIndexService.class);
			}
		}
	}

	/**
	 * Stops the given index. Package-visible for testing.
	 */
	void stopIndex(SearchIndex index) {
		index.stop();
	}

	private void closeEmbedder() {
		if (_embedder != null) {
			_embedder.close();
		}
	}

	/**
	 * The index of the application.
	 *
	 * @throws IllegalStateException
	 *         When the service is not running.
	 */
	public SearchIndex index() {
		SearchIndex index = _index;
		if (index == null) {
			throw new IllegalStateException("The search index is not running.");
		}
		return index;
	}

	/**
	 * Where the index stands, as <code>searchStatus()</code> answers it.
	 *
	 * <p>
	 * A new dictionary on each call, with the keys {@link SearchScriptFunctions#STATUS_READY},
	 * {@link SearchScriptFunctions#STATUS_INDEXED_REVISION},
	 * {@link SearchScriptFunctions#STATUS_HEAD_REVISION},
	 * {@link SearchScriptFunctions#STATUS_PENDING_REVISIONS},
	 * {@link SearchScriptFunctions#STATUS_REBUILDING}, {@link SearchScriptFunctions#STATUS_BUILD_TOTAL},
	 * {@link SearchScriptFunctions#STATUS_BUILD_DONE}, {@link SearchScriptFunctions#STATUS_MEANING},
	 * {@link SearchScriptFunctions#STATUS_LAST_ERROR} and
	 * {@link SearchScriptFunctions#STATUS_EMBEDDER_PROBLEM}. Two summaries of the same state are
	 * equal.
	 * </p>
	 *
	 * @throws IllegalStateException
	 *         When the index is not running.
	 */
	public Map<String, Object> statusSummary() {
		IndexStatus status = index().status();
		Map<String, Object> result = new LinkedHashMap<>();
		result.put(SearchScriptFunctions.STATUS_READY, status.ready());
		result.put(SearchScriptFunctions.STATUS_INDEXED_REVISION, status.indexedRevision());
		result.put(SearchScriptFunctions.STATUS_HEAD_REVISION, status.headRevision());
		result.put(SearchScriptFunctions.STATUS_PENDING_REVISIONS, status.pendingRevisions());
		result.put(SearchScriptFunctions.STATUS_REBUILDING, status.rebuilding());
		result.put(SearchScriptFunctions.STATUS_BUILD_TOTAL, status.buildTotal());
		result.put(SearchScriptFunctions.STATUS_BUILD_DONE, status.buildDone());
		result.put(SearchScriptFunctions.STATUS_MEANING, status.meaning());
		result.put(SearchScriptFunctions.STATUS_LAST_ERROR, status.lastError());
		result.put(SearchScriptFunctions.STATUS_EMBEDDER_PROBLEM, embedderProblem());
		return result;
	}

	/**
	 * The running service.
	 */
	public static SearchIndexService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * The running service, for an operation the user asked for.
	 *
	 * @throws TopLogicException
	 *         When the service is not active, with a message for the user.
	 */
	public static SearchIndexService activeInstance() {
		if (!Module.INSTANCE.isActive()) {
			throw new TopLogicException(com.top_logic.search.script.I18NConstants.ERROR_SEARCH_INDEX_NOT_ACTIVE);
		}
		return getInstance();
	}

	/**
	 * Module of the {@link SearchIndexService}.
	 */
	public static final class Module extends TypedRuntimeModule<SearchIndexService> {

		/** The module. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton.
		}

		@Override
		public Class<SearchIndexService> getImplementation() {
			return SearchIndexService.class;
		}
	}

}
