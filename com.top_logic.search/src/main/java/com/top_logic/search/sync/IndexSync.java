/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.sync;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Function;
import java.util.function.Supplier;

import com.top_logic.basic.Logger;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.event.HasModelPartChanged;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.search.content.IndexedClasses;
import com.top_logic.search.embed.Embedder;
import com.top_logic.search.embed.EmbeddingException;
import com.top_logic.search.lucene.Generations;
import com.top_logic.search.lucene.IndexGeneration;
import com.top_logic.search.text.Chunker;

/**
 * Keeps the index in step with the knowledge base, by pulling the history.
 *
 * <h2>One code path</h2>
 *
 * <p>
 * A commit only wakes the worker; the {@link UpdateListener} does nothing else, so it can neither
 * fail nor slow down a commit. The worker reads every change after its watermark from the
 * database ({@link ChangeCollector}), re-indexes the changed objects in batches and commits the new
 * watermark with the Lucene commit that holds their chunks. A crash, a restart, a long downtime and
 * normal work are the same loop. Replaying a range is safe, because an object's chunks are replaced
 * as a whole.
 * </p>
 *
 * <h2>Generations</h2>
 *
 * <p>
 * The indexed classes of the model, the chunking and the embedding model have a fingerprint. When the newest built
 * generation was built with another one, a new generation is built beside it: first every indexed
 * object, from a key file and in batches ({@link BuildKeys}), then the history since the build
 * started. The old generation serves searches - with words only when its vectors come from another
 * model - until the new one has caught up, then the new one serves and the old one is deleted. A
 * build reuses the old generation's vectors of unchanged texts, so a change of the analysis or of
 * the indexed classes embeds only the texts that are new.
 * </p>
 *
 * <h2>Model changes</h2>
 *
 * <p>
 * A commit that changes the model - a class, an attribute, an annotation - makes the worker compute
 * the indexed classes anew before its next step. When that changes the fingerprint, a new generation
 * is built as above, while the current one goes on serving and following the commits with the new
 * indexed classes. A build that was started for an outdated fingerprint is dropped and started anew.
 * </p>
 *
 * <h2>Threads</h2>
 *
 * <p>
 * One worker thread per index, of low priority, in a system interaction that moves to the newest
 * revision before each step. Searches run on the callers' threads against the serving generation,
 * under a read lock, so a switch never closes a generation a search is reading.
 * </p>
 *
 * <h2>Cluster</h2>
 *
 * <p>
 * Each node keeps its own index and reads the shared history itself, so it sees the commits of all
 * nodes, with the lag of the node's refetch. Nothing is shared and nothing is locked.
 * </p>
 */
public final class IndexSync {

	/** Commit data of a generation being built: the revision the build started at. */
	static final String BUILD_REVISION = "buildRevision";

	/** Commit data of a generation being built: the offset in the key file reached so far. */
	static final String BUILD_OFFSET = "buildOffset";

	/** Commit data of a generation being built: how many objects it has to index. */
	static final String BUILD_TOTAL = "buildTotal";

	/** Commit data of a generation being built: how many objects are done. */
	static final String BUILD_DONE = "buildDone";

	/**
	 * Commit data of a built generation: some of its chunks were written without the vectors of its
	 * model, because another embedder or none was in use. It serves, but the next start with its
	 * model builds a new generation, which embeds only these chunks.
	 */
	static final String VECTORS_MISSING = "vectorsMissing";

	/**
	 * Commit data of a generation: the commit date of the revision it stands at, its
	 * {@link IndexGeneration#WATERMARK} or, while it is built, its {@link #BUILD_REVISION}.
	 *
	 * <p>
	 * A revision number alone does not tell whether a generation belongs to the database: a new
	 * database, or one restored from a backup, numbers its revisions anew. A generation whose
	 * revision has another date in the database, or does not exist there, is not used.
	 * </p>
	 */
	static final String REVISION_DATE = "revisionDate";

	/** How long the worker sleeps when nothing woke it. */
	private static final long IDLE_MILLIS = 5_000;

	/** The longest pause after repeated failures. */
	private static final long MAX_BACKOFF_MILLIS = 10 * 60_000;

	/**
	 * What the sync works with.
	 *
	 * @param kb
	 *        The knowledge base to follow.
	 * @param root
	 *        The directory of the generations.
	 * @param types
	 *        Computes the indexed classes from the current model: when the sync is created, and
	 *        again after each commit that changes the model.
	 * @param chunker
	 *        How texts are cut.
	 * @param maxTextChars
	 *        The longest text indexed of one attribute.
	 * @param embedder
	 *        The embedder, or <code>null</code> for words only.
	 * @param embedderUnavailable
	 *        Whether an embedder is configured but could not be created: then the newest built
	 *        generation serves and catches up with words only, instead of a new build that deletes
	 *        its vectors.
	 * @param fingerprint
	 *        The fingerprint of the configuration with the given indexed classes.
	 * @param batchSize
	 *        Objects per batch.
	 * @param revisionSlice
	 *        Revisions of the history read at once.
	 * @param buildMillis
	 *        How long one step of a build works before the worker commits and looks at the history.
	 */
	public record Settings(KnowledgeBase kb, Path root, Supplier<IndexedClasses> types, Chunker chunker,
			int maxTextChars, Embedder embedder, boolean embedderUnavailable,
			Function<IndexedClasses, String> fingerprint, int batchSize, int revisionSlice, long buildMillis) {
		// A plain carrier.
	}

	/**
	 * What the index holds of the model at a time, and the workers that read it.
	 *
	 * @param types
	 *        The indexed classes.
	 * @param fingerprint
	 *        The fingerprint of the configuration with these classes.
	 * @param collector
	 *        Reads the changes of their objects from the history.
	 * @param indexer
	 *        Indexes their objects with the configured embedder.
	 * @param wordsIndexer
	 *        Indexes their objects without vectors.
	 */
	private record Content(IndexedClasses types, String fingerprint, ChangeCollector collector,
			ObjectIndexer indexer, ObjectIndexer wordsIndexer) {
		// A plain carrier.
	}

	/**
	 * A generation and its number.
	 */
	private record Gen(int number, IndexGeneration index) {
		Map<String, String> data() {
			return index.commitData();
		}

		long watermark() {
			String value = data().get(IndexGeneration.WATERMARK);
			return value == null ? -1 : Long.parseLong(value);
		}

		boolean built() {
			return data().containsKey(IndexGeneration.WATERMARK);
		}
	}

	/**
	 * The serving generation of a search, as long as the search holds it.
	 *
	 * @param index
	 *        The generation.
	 * @param vectors
	 *        Whether its vectors come from the configured embedder, so a query vector can be compared
	 *        with them.
	 * @param watermark
	 *        The revision it has reached.
	 */
	public record Serving(IndexGeneration index, boolean vectors, long watermark) {
		// A plain carrier.
	}

	/**
	 * A search on the serving generation.
	 */
	@FunctionalInterface
	public interface ServingFunction<T> {

		/**
		 * Searches; <code>serving</code> is <code>null</code> when no generation is built yet.
		 */
		T apply(Serving serving) throws IOException;
	}

	private final Settings _settings;

	private final Generations _generations;

	private final String _model;

	private final ReentrantReadWriteLock _switch = new ReentrantReadWriteLock();

	private final Object _wake = new Object();

	private final Object _progress = new Object();

	private final UpdateListener _listener = this::notifyUpdate;

	private volatile Content _content;

	/** A commit changed the model, so the indexed classes are computed anew. */
	private volatile boolean _modelChanged;

	private volatile Gen _serving;

	private volatile Gen _building;

	private volatile boolean _running;

	private volatile boolean _woken;

	/** A new generation is to be built, see {@link #rebuild()}. */
	private volatile boolean _rebuildRequested;

	private volatile long _head = -1;

	private volatile String _lastError;

	/** Guarded by {@link #_wake}: the worker has ended. */
	private boolean _ended;

	/** Guarded by {@link #_wake}: the stop gave up waiting, so the worker closes the generations. */
	private boolean _closeAtEnd;

	private Thread _thread;

	private Runnable _beforeCommit = () -> {
		// No hook by default.
	};

	private int _largestBatch;

	/**
	 * Creates an {@link IndexSync}; {@link #start()} opens the generations and starts the worker.
	 */
	public IndexSync(Settings settings) {
		_settings = settings;
		_generations = new Generations(settings.root());
		_model = settings.embedder() == null ? "" : settings.embedder().fingerprint();
		_content = content(settings.types().get());
	}

	private Content content(IndexedClasses types) {
		return new Content(types, _settings.fingerprint().apply(types), new ChangeCollector(_settings.kb(), types),
			new ObjectIndexer(_settings.kb(), types, _settings.chunker(), _settings.maxTextChars(),
				_settings.embedder()),
			new ObjectIndexer(_settings.kb(), types, _settings.chunker(), _settings.maxTextChars(), null));
	}

	/**
	 * The indexed classes of the current model.
	 */
	public IndexedClasses types() {
		return _content.types();
	}

	/**
	 * The fingerprint of the configuration with the indexed classes of the current model.
	 */
	public String fingerprint() {
		return _content.fingerprint();
	}

	/**
	 * Opens the generations, registers for commits and starts the worker.
	 */
	public void start() throws IOException {
		try {
			openGenerations();
		} catch (IOException | RuntimeException ex) {
			closeGenerations();
			throw ex;
		}
		_running = true;
		_settings.kb().addUpdateListener(_listener);
		_thread = new Thread(this::work, "tl-search " + _settings.root().getFileName());
		_thread.setDaemon(true);
		_thread.setPriority(Thread.MIN_PRIORITY);
		_thread.start();
	}

	/**
	 * Stops the worker after its current batch and closes the generations.
	 *
	 * <p>
	 * Work after the last commit is not committed: it is replayed from the history at the next
	 * start.
	 * </p>
	 */
	public void stop() {
		_running = false;
		_settings.kb().removeUpdateListener(_listener);
		wake();
		if (_thread != null) {
			try {
				_thread.join(120_000);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
			_thread = null;
			synchronized (_wake) {
				if (!_ended) {
					// Closing the generations under the worker would fail its batch; it closes them itself.
					_closeAtEnd = true;
					Logger.error("The index worker did not stop within two minutes. It closes the index when its"
						+ " current batch ends.", IndexSync.class);
					return;
				}
			}
		}
		closeGenerations();
	}

	private void closeGenerations() {
		_switch.writeLock().lock();
		try {
			close(_building);
			close(_serving);
			_building = null;
			_serving = null;
		} finally {
			_switch.writeLock().unlock();
		}
		synchronized (_progress) {
			_progress.notifyAll();
		}
	}

	private void openGenerations() throws IOException {
		List<Integer> numbers = _generations.numbers();
		Integer matching = null;
		Integer newestBuilt = null;
		Integer unbuiltMatching = null;
		for (int i = numbers.size() - 1; i >= 0; i--) {
			int number = numbers.get(i);
			Map<String, String> data = IndexGeneration.readCommitData(_generations.path(number));
			boolean built = data.containsKey(IndexGeneration.WATERMARK);
			if (data.containsKey(IndexGeneration.FINGERPRINT) && !ofThisDatabase(data)) {
				// Deleted below, as no generation of the knowledge base.
				Logger.info("Index generation " + number + " in " + _settings.root()
					+ " was written for another database, it is not used.", IndexSync.class);
				continue;
			}
			boolean same = _content.fingerprint().equals(data.get(IndexGeneration.FINGERPRINT))
				&& !data.containsKey(VECTORS_MISSING);
			if (built && same && matching == null) {
				matching = number;
			}
			if (built && newestBuilt == null) {
				newestBuilt = number;
			}
			if (!built && same && unbuiltMatching == null) {
				unbuiltMatching = number;
			}
		}
		Integer serving = matching != null ? matching : newestBuilt;
		Integer building;
		if (_settings.embedderUnavailable() && newestBuilt != null) {
			// Keep everything for the start at which the embedder is back.
			serving = newestBuilt;
			building = null;
		} else {
			if (unbuiltMatching != null && (matching == null || unbuiltMatching > matching)) {
				// A build of the same content that a restart interrupted, e.g. a requested rebuild.
				building = unbuiltMatching;
			} else {
				building = matching != null ? null : Integer.valueOf(_generations.next());
			}
			for (int number : numbers) {
				if (!Integer.valueOf(number).equals(serving) && !Integer.valueOf(number).equals(building)) {
					_generations.delete(number);
				}
			}
		}
		if (serving != null) {
			_serving = new Gen(serving, IndexGeneration.open(_generations.path(serving)));
		}
		if (building != null) {
			_building = new Gen(building, IndexGeneration.open(_generations.path(building)));
			Logger.info("Building index generation " + building + " in " + _settings.root()
				+ (serving == null ? "." : ", generation " + serving + " serves meanwhile."), IndexSync.class);
		}
	}

	/**
	 * Runs a search on the serving generation.
	 */
	public <T> T withServing(ServingFunction<T> search) throws IOException {
		_switch.readLock().lock();
		try {
			Gen serving = _serving;
			if (serving == null) {
				return search.apply(null);
			}
			return search.apply(new Serving(serving.index(), vectors(serving), serving.watermark()));
		} finally {
			_switch.readLock().unlock();
		}
	}

	/**
	 * Whether the serving generation holds vectors of the configured embedder, at the moment of the
	 * call; {@link Serving#vectors()} is the answer for a search.
	 */
	public boolean servesVectors() {
		return vectors(_serving);
	}

	private boolean vectors(Gen gen) {
		return gen != null && _settings.embedder() != null
			&& _model.equals(gen.data().get(IndexGeneration.EMBEDDING_MODEL));
	}

	/**
	 * The revision up to which the serving generation holds every change; -1 before the first build.
	 */
	public long indexedRevision() {
		Gen serving = _serving;
		return serving == null ? -1 : serving.watermark();
	}

	/**
	 * Where the index stands.
	 */
	public IndexStatus status() {
		Gen serving = _serving;
		Gen building = _building;
		long head = Math.max(_head, _settings.kb().getHistoryManager().getLastRevision());
		long indexed = serving == null ? -1 : serving.watermark();
		long total = 0;
		long done = 0;
		if (building != null) {
			Map<String, String> data = building.data();
			total = Long.parseLong(data.getOrDefault(BUILD_TOTAL, "0"));
			done = building.built() ? total : Long.parseLong(data.getOrDefault(BUILD_DONE, "0"));
		}
		return new IndexStatus(serving != null, indexed, head, Math.max(0, head - indexed),
			building(), total, done, vectors(serving), _lastError);
	}

	/**
	 * Builds a new generation from all indexed objects in the background, while the current one
	 * goes on serving searches and following commits; the new generation serves once it has caught
	 * up.
	 *
	 * <p>
	 * When a generation is already being built, that build is the rebuild. A restart of the
	 * application continues the build.
	 * </p>
	 */
	public void rebuild() {
		_rebuildRequested = true;
		wake();
	}

	/**
	 * Waits until the worker commits or switches a generation, or the given time has passed.
	 *
	 * @return Whether the index still runs; <code>false</code> after {@link #stop()} or when the
	 *         waiting thread is interrupted.
	 */
	public boolean awaitProgress(long timeoutMillis) {
		synchronized (_progress) {
			if (!_running) {
				return false;
			}
			try {
				_progress.wait(timeoutMillis);
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				return false;
			}
			return _running;
		}
	}

	/**
	 * Waits until the serving generation holds every change up to the given revision.
	 *
	 * @return Whether it does.
	 */
	public boolean awaitRevision(long revision, long timeoutMillis) {
		long deadline = System.currentTimeMillis() + timeoutMillis;
		wake();
		synchronized (_progress) {
			while (indexedRevision() < revision) {
				long left = deadline - System.currentTimeMillis();
				if (left <= 0 || !_running) {
					return false;
				}
				try {
					_progress.wait(left);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
					return false;
				}
			}
			return true;
		}
	}

	private void notifyUpdate(KnowledgeBase sender, UpdateEvent event) {
		try {
			_head = Math.max(_head, event.getCommitNumber());
			if (!_modelChanged && HasModelPartChanged.INSTANCE.hasModelPartChanged(event.getChanges())) {
				_modelChanged = true;
			}
			wake();
		} catch (Throwable ex) {
			// A listener that throws fails the committer's call although the data is saved.
		}
	}

	private void wake() {
		synchronized (_wake) {
			_woken = true;
			_wake.notifyAll();
		}
	}

	private void work() {
		int failures = 0;
		while (_running) {
			boolean worked;
			try {
				worked = ThreadContext.inSystemContext(IndexSync.class, this::step);
				failures = 0;
				_lastError = null;
			} catch (Throwable ex) {
				failures++;
				_lastError = ex.getClass().getSimpleName() + ": " + ex.getMessage();
				Logger.error("The index worker failed, it tries again: " + _lastError, ex, IndexSync.class);
				backOff(Math.min(MAX_BACKOFF_MILLIS, 1_000L << Math.min(failures, 20)));
				continue;
			}
			if (!worked) {
				pause(IDLE_MILLIS);
			}
		}
		boolean close;
		synchronized (_wake) {
			_ended = true;
			close = _closeAtEnd;
		}
		if (close) {
			closeGenerations();
		}
	}

	private void pause(long millis) {
		synchronized (_wake) {
			if (!_woken && _running) {
				try {
					_wake.wait(millis);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
				}
			}
			_woken = false;
		}
	}

	/**
	 * Waits the given time after a failure: a commit does not end the wait, only a stop.
	 */
	private void backOff(long millis) {
		long deadline = System.currentTimeMillis() + millis;
		synchronized (_wake) {
			for (long left = millis; left > 0 && _running; left = deadline - System.currentTimeMillis()) {
				try {
					_wake.wait(left);
				} catch (InterruptedException ex) {
					Thread.currentThread().interrupt();
					return;
				}
			}
			_woken = false;
		}
	}

	/**
	 * One step of work.
	 *
	 * @return Whether there was something to do.
	 */
	private boolean step() throws IOException, EmbeddingException {
		HistoryManager history = _settings.kb().getHistoryManager();
		history.updateSessionRevision();
		long head = history.getSessionRevision();
		_head = Math.max(_head, head);
		boolean worked = false;
		if (_modelChanged) {
			_modelChanged = false;
			try {
				worked = followModel();
			} catch (IOException | RuntimeException ex) {
				_modelChanged = true;
				throw ex;
			}
		}
		if (_rebuildRequested) {
			if (_building == null) {
				int number = _generations.next();
				_building = new Gen(number, IndexGeneration.open(_generations.path(number)));
				Logger.info("Rebuilding the index " + _settings.root() + " in generation " + number + ".",
					IndexSync.class);
			}
			_rebuildRequested = false;
			worked = true;
		}
		Gen serving = _serving;
		if (serving != null && serving.watermark() < head && _running) {
			worked = catchUp(serving, null, head);
		}
		Gen building = _building;
		if (building != null && _running) {
			if (!building.built()) {
				build(building, head);
				worked = true;
			} else {
				if (building.watermark() < head) {
					worked |= catchUp(building, reuseFor(building), head);
				}
				// In the same step: under steady commits the next step finds a newer head again.
				if (building.watermark() >= head) {
					switchTo(building);
					worked = true;
				}
			}
		}
		return worked;
	}

	/**
	 * Computes the indexed classes of the current model; a changed fingerprint drops a build for an
	 * outdated one and starts a build of a new generation, unless the serving one already has it.
	 *
	 * @return Whether a build was dropped or started.
	 */
	private boolean followModel() throws IOException {
		Content previous = _content;
		Content next = content(_settings.types().get());
		String fingerprint = next.fingerprint();
		if (fingerprint.equals(previous.fingerprint())) {
			_content = next;
			return false;
		}
		boolean worked = false;
		Gen building = _building;
		String buildFingerprint = building == null ? null : building.data().get(IndexGeneration.FINGERPRINT);
		if (buildFingerprint != null && !buildFingerprint.equals(fingerprint)) {
			// A build that has not stamped a fingerprint yet takes the new one when it starts.
			_building = null;
			close(building);
			_generations.delete(building.number());
			worked = true;
		}
		Gen serving = _serving;
		if (_building == null
			&& (serving == null || !fingerprint.equals(serving.data().get(IndexGeneration.FINGERPRINT)))) {
			int number = _generations.next();
			_building = new Gen(number, IndexGeneration.open(_generations.path(number)));
			worked = true;
		}
		// Only now, so that whoever sees the new fingerprint also sees the build, and a failure to
		// create the generation is repeated.
		_content = next;
		if (worked) {
			Logger.info("The indexed classes of the model changed, " + (_building == null
				? "the serving generation of the index " + _settings.root() + " holds them."
				: "building index generation " + _building.number() + " in " + _settings.root() + "."),
				IndexSync.class);
		}
		return worked;
	}

	private IndexGeneration reuseFor(Gen building) {
		Gen serving = _serving;
		if (serving == null || building.data().get(IndexGeneration.EMBEDDING_MODEL) == null) {
			return null;
		}
		return building.data().get(IndexGeneration.EMBEDDING_MODEL)
			.equals(serving.data().get(IndexGeneration.EMBEDDING_MODEL)) ? serving.index() : null;
	}

	/**
	 * Indexes the next slice of the history into the given generation.
	 *
	 * @return Whether the generation moved on.
	 */
	private boolean catchUp(Gen gen, IndexGeneration reuse, long head) throws IOException, EmbeddingException {
		long watermark = gen.watermark();
		HistoryManager history = _settings.kb().getHistoryManager();
		if (watermark + 1 < history.getFirstRevision()) {
			// The history before the first revision is gone; only a new build can recover.
			if (gen == _building) {
				gen.index().deleteAll();
				commit(gen, new HashMap<>());
				Logger.warn("The history of the index " + _settings.root() + " was compacted after revision "
					+ watermark + ", generation " + gen.number() + " is built again.", IndexSync.class);
				return true;
			}
			if (_building == null) {
				int number = _generations.next();
				_building = new Gen(number, IndexGeneration.open(_generations.path(number)));
				Logger.warn("The history of the index " + _settings.root() + " was compacted after revision "
					+ watermark + ", building generation " + number + ".", IndexSync.class);
				return true;
			}
			// The serving generation stays where it is until the build switches.
			return false;
		}
		long target = Math.min(head, watermark + _settings.revisionSlice());
		Content content = _content;
		Set<ObjectKey> changed = content.collector().changed(watermark, target);
		Map<String, String> data = new HashMap<>(gen.data());
		boolean ownModel = _model.equals(data.get(IndexGeneration.EMBEDDING_MODEL));
		if (!changed.isEmpty() && !ownModel) {
			// The serving generation of another model: its vectors must not be mixed with this one's.
			data.put(VECTORS_MISSING, "true");
		}
		indexAll(gen, ownModel ? content.indexer() : content.wordsIndexer(), reuse, new ArrayList<>(changed), head);
		data.put(IndexGeneration.WATERMARK, Long.toString(target));
		commit(gen, data);
		return true;
	}

	private void build(Gen gen, long head) throws IOException, EmbeddingException {
		Map<String, String> data = new HashMap<>(gen.data());
		Path keys = gen.index().path().resolve(BuildKeys.FILE);
		Content content = _content;
		if (!data.containsKey(BUILD_REVISION) || !Files.exists(keys)) {
			gen.index().deleteAll();
			long total = BuildKeys.write(keys, content.types());
			data = new HashMap<>();
			data.put(IndexGeneration.FINGERPRINT, content.fingerprint());
			data.put(IndexGeneration.EMBEDDING_MODEL, _model);
			data.put(BUILD_REVISION, Long.toString(head));
			data.put(BUILD_OFFSET, "0");
			data.put(BUILD_TOTAL, Long.toString(total));
			data.put(BUILD_DONE, "0");
			commit(gen, data);
			return;
		}
		long offset = Long.parseLong(data.get(BUILD_OFFSET));
		long done = Long.parseLong(data.getOrDefault(BUILD_DONE, "0"));
		long deadline = System.currentTimeMillis() + _settings.buildMillis();
		IndexGeneration reuse = reuseFor(gen);
		boolean end = false;
		while (_running && !end && System.currentTimeMillis() < deadline) {
			BuildKeys.Batch batch = BuildKeys.read(keys, offset, _settings.batchSize());
			List<ObjectKey> objects = new ArrayList<>(batch.ids().size());
			for (String id : batch.ids()) {
				objects.add(ObjectKey.fromStringObjectKey(_settings.kb().getMORepository(), id));
			}
			indexBatch(content.indexer(), gen.index(), reuse, objects, head);
			offset = batch.next();
			done += batch.ids().size();
			end = batch.end();
		}
		if (end) {
			Map<String, String> built = new HashMap<>();
			built.put(IndexGeneration.FINGERPRINT, data.get(IndexGeneration.FINGERPRINT));
			built.put(IndexGeneration.EMBEDDING_MODEL, data.get(IndexGeneration.EMBEDDING_MODEL));
			built.put(IndexGeneration.WATERMARK, data.get(BUILD_REVISION));
			built.put(BUILD_TOTAL, data.get(BUILD_TOTAL));
			commit(gen, built);
			Files.deleteIfExists(keys);
		} else {
			data.put(BUILD_OFFSET, Long.toString(offset));
			data.put(BUILD_DONE, Long.toString(done));
			commit(gen, data);
		}
	}

	private void indexAll(Gen gen, ObjectIndexer indexer, IndexGeneration reuse, List<ObjectKey> keys,
			long revision) throws IOException, EmbeddingException {
		int size = _settings.batchSize();
		for (int start = 0; start < keys.size(); start += size) {
			indexBatch(indexer, gen.index(), reuse, keys.subList(start, Math.min(keys.size(), start + size)),
				revision);
		}
	}

	private void indexBatch(ObjectIndexer indexer, IndexGeneration target, IndexGeneration reuse,
			List<ObjectKey> keys, long revision) throws IOException, EmbeddingException {
		synchronized (this) {
			_largestBatch = Math.max(_largestBatch, keys.size());
		}
		indexer.index(target, reuse, keys, revision);
	}

	private void commit(Gen gen, Map<String, String> data) throws IOException {
		_beforeCommit.run();
		Map<String, String> stamped = new HashMap<>(data);
		String revision = revisionOf(stamped);
		String date = revision == null ? null : revisionDate(Long.parseLong(revision));
		if (date != null) {
			stamped.put(REVISION_DATE, date);
		} else {
			stamped.remove(REVISION_DATE);
		}
		gen.index().commit(stamped);
		synchronized (_progress) {
			_progress.notifyAll();
		}
	}

	/**
	 * The revision the generation with the given commit data stands at, see {@link #REVISION_DATE}.
	 */
	private static String revisionOf(Map<String, String> data) {
		String watermark = data.get(IndexGeneration.WATERMARK);
		return watermark != null ? watermark : data.get(BUILD_REVISION);
	}

	/**
	 * The commit date of the given revision in the knowledge base, <code>null</code> when it has
	 * none.
	 */
	private String revisionDate(long commitNumber) {
		if (commitNumber <= 0) {
			return null;
		}
		Revision revision = _settings.kb().getHistoryManager().getRevision(commitNumber);
		return revision == null ? null : Long.toString(revision.getDate());
	}

	/**
	 * Whether the generation with the given commit data was written for the database of the
	 * knowledge base, see {@link #REVISION_DATE}.
	 *
	 * <p>
	 * A revision the database once had but no longer keeps, after a compaction of its history,
	 * does not decide it: the generation catches up as far as the history reaches.
	 * </p>
	 */
	private boolean ofThisDatabase(Map<String, String> data) {
		String revisionText = revisionOf(data);
		if (revisionText == null) {
			// Nothing indexed yet.
			return true;
		}
		long commitNumber = Long.parseLong(revisionText);
		if (commitNumber <= 0) {
			return true;
		}
		HistoryManager history = _settings.kb().getHistoryManager();
		if (commitNumber > history.getLastRevision()) {
			return false;
		}
		Revision revision = history.getRevision(commitNumber);
		if (revision == null) {
			return true;
		}
		return Long.toString(revision.getDate()).equals(data.get(REVISION_DATE));
	}

	private void switchTo(Gen building) throws IOException {
		Gen old;
		_switch.writeLock().lock();
		try {
			old = _serving;
			_serving = building;
		} finally {
			_switch.writeLock().unlock();
		}
		Logger.info("Index generation " + building.number() + " in " + _settings.root() + " serves now.",
			IndexSync.class);
		if (old != null) {
			old.index().close();
			_generations.delete(old.number());
		}
		// Only now, so that whoever sees no build any more also sees the old generation gone.
		_building = null;
		synchronized (_progress) {
			_progress.notifyAll();
		}
	}

	private static void close(Gen gen) {
		if (gen == null) {
			return;
		}
		try {
			gen.index().close();
		} catch (IOException ex) {
			Logger.error("Cannot close index generation " + gen.number() + ".", ex, IndexSync.class);
		}
	}

	/**
	 * Test seam: runs before every commit of the worker; a hook that throws makes the worker fail
	 * between writing chunks and committing them, as a crash would.
	 */
	void setBeforeCommit(Runnable hook) {
		_beforeCommit = hook;
	}

	/**
	 * Test seam: the most objects the worker held in one batch so far.
	 */
	synchronized int largestBatch() {
		return _largestBatch;
	}

	/**
	 * Whether a generation is being built, or a requested {@link #rebuild()} is about to start one.
	 */
	public boolean building() {
		return _building != null || _rebuildRequested;
	}

}
