/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.sync;

import static com.top_logic.search.config.IndexTestModel.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.search.ObjectIds;
import com.top_logic.search.SearchIndex;
import com.top_logic.search.SearchIndexConfig;
import com.top_logic.search.content.IndexedClass;
import com.top_logic.search.embed.HashingEmbedder;
import com.top_logic.search.lucene.Generations;
import com.top_logic.search.lucene.HybridSearch;
import com.top_logic.search.lucene.IndexFilter;
import com.top_logic.search.lucene.IndexFixture;
import com.top_logic.search.lucene.IndexGeneration;
import com.top_logic.search.lucene.Rrf;
import com.top_logic.search.lucene.StoredChunk;
import com.top_logic.search.text.Chunker;
import com.top_logic.util.model.ModelService;

/**
 * The index follows the knowledge base by its history: creates, updates, deletes and changes of a
 * link table reach it, a stop and a crash are caught up from the watermark, a lost history and a
 * changed configuration build a new generation - without embedding unchanged texts again -, a
 * change of the model is followed by a new generation, a generation of another database is not
 * used, and the worker holds one batch of objects however many there are.
 */
public class TestIndexSync extends BasicTestCase {

	private static final long WAIT = 60_000;

	private static final String CONFIG = """
		<index batch-size="16"/>
		""";

	/** {@link #CONFIG} with another chunk size, which keeps the short texts of the tests as they are. */
	private static final String OTHER_CHUNKING = """
		<index batch-size="16">
			<chunking max-chars="1100"/>
		</index>
		""";

	/** {@link #CONFIG} with an embedder. */
	private static final String WITH_EMBEDDER = """
		<index batch-size="16" embedder="hashing">
			<embedders>
				<embedder class="com.top_logic.search.embed.HashingEmbedder" dimensions="32" name="hashing"/>
			</embedders>
		</index>
		""";

	/** A module the tests of model changes create and delete again. */
	private static final String DYNAMIC_MODULE = "test.searchindex.dynamic";

	private Path _dir;

	private final List<SearchIndex> _open = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dir = IndexFixture.tempDir("tl-search-sync");
	}

	@Override
	protected void tearDown() throws Exception {
		for (SearchIndex index : _open) {
			index.stop();
		}
		IndexFixture.deleteRecursively(_dir);
		super.tearDown();
	}

	/** A created object is found, an update replaces its chunks, a delete removes them. */
	public void testCreateUpdateDelete() throws IOException {
		SearchIndex index = start(CONFIG, HashingEmbedder.create(32));
		TLObject statement = committed(() -> create(STATEMENT, Map.of("text", "Alpha pumps are loud.")));
		await(index);
		assertEquals(List.of("Alpha pumps are loud."), texts(index, statement, "text"));

		committed(() -> {
			update(statement, Map.of("text", "Beta valves leak."));
			return null;
		});
		await(index);
		assertEquals(List.of("Beta valves leak."), texts(index, statement, "text"));

		String id = ObjectIds.idOf(statement);
		delete(List.of(statement));
		await(index);
		assertTrue(chunks(index, id).isEmpty());
	}

	/**
	 * A change only of a link table - a multiple reference - re-indexes its owner: the text of the
	 * reference is the label of the referenced object.
	 */
	public void testLinkChangeReindexesTheOwner() throws IOException {
		SearchIndex index = start(CONFIG, HashingEmbedder.create(32));
		TLObject[] made = committed(() -> {
			TLObject first = create(PROJECT, Map.of("name", "First"));
			TLObject second = create(PROJECT, Map.of("name", "Second"));
			TLObject statement = create(STATEMENT, Map.of("text", "Gamma compressor.", "related", List.of(first)));
			return new TLObject[] { first, second, statement };
		});
		await(index);
		assertEquals(List.of(label(made[0])), texts(index, made[2], "related"));

		committed(() -> {
			update(made[2], Map.of("related", List.of(made[1])));
			return null;
		});
		await(index);
		assertEquals(List.of(label(made[1])), texts(index, made[2], "related"));
	}

	/**
	 * Changes made while the index was stopped are read from the history at the next start - only
	 * those, without a new build.
	 */
	public void testCatchUpAfterStop() throws IOException {
		SearchIndex first = start(CONFIG, HashingEmbedder.create(32));
		TLObject kept = committed(() -> create(STATEMENT, Map.of("text", "Delta first version.")));
		TLObject gone = committed(() -> create(STATEMENT, Map.of("text", "Epsilon to be deleted.")));
		await(first);
		int generation = generations();
		stop(first);

		TLObject added = committed(() -> create(STATEMENT, Map.of("text", "Zeta added while stopped.")));
		committed(() -> {
			update(kept, Map.of("text", "Delta second version."));
			return null;
		});
		String goneId = ObjectIds.idOf(gone);
		delete(List.of(gone));

		HashingEmbedder embedder = HashingEmbedder.create(32);
		SearchIndex second = start(CONFIG, embedder);
		await(second);
		assertEquals(List.of("Zeta added while stopped."), texts(second, added, "text"));
		assertEquals(List.of("Delta second version."), texts(second, kept, "text"));
		assertTrue(chunks(second, goneId).isEmpty());
		assertEquals("The same generation catches up.", generation, generations());
		assertEquals("Only the two changed texts are embedded.", 2, embedder.texts());
	}

	/**
	 * The worker fails after writing chunks and before committing them, then the node stops: the next
	 * start indexes the object from the watermark.
	 */
	public void testCrashBeforeCommit() throws IOException, InterruptedException {
		SearchIndex first = start(CONFIG, HashingEmbedder.create(32));
		await(first);
		AtomicInteger crashes = new AtomicInteger();
		first.sync().setBeforeCommit(() -> {
			crashes.incrementAndGet();
			throw new IllegalStateException("Simulated crash before commit.");
		});
		TLObject lost = committed(() -> create(STATEMENT, Map.of("text", "Eta written but never committed.")));
		long deadline = System.currentTimeMillis() + WAIT;
		while (crashes.get() == 0 && System.currentTimeMillis() < deadline) {
			Thread.sleep(50);
		}
		assertTrue("The worker reached the commit.", crashes.get() > 0);
		assertTrue("Commits go on while the worker fails.",
			committed(() -> create(STATEMENT, Map.of("text", "Theta committed meanwhile."))) != null);
		stop(first);

		SearchIndex second = start(CONFIG, HashingEmbedder.create(32));
		await(second);
		assertEquals(List.of("Eta written but never committed."), texts(second, lost, "text"));
	}

	/**
	 * A watermark the history no longer reaches - after a compaction of the history - builds a new
	 * generation, which then serves with every object.
	 */
	public void testLostHistoryBuildsAgain() throws IOException {
		SearchIndex first = start(CONFIG, HashingEmbedder.create(32));
		TLObject statement = committed(() -> create(STATEMENT, Map.of("text", "Iota before the gap.")));
		await(first);
		int generation = generations();
		stop(first);

		try (IndexGeneration gen = IndexGeneration.open(new Generations(_dir).path(generation))) {
			Map<String, String> data = new HashMap<>(gen.commitData());
			data.put(IndexGeneration.WATERMARK, "-5");
			gen.commit(data);
		}

		SearchIndex second = start(CONFIG, HashingEmbedder.create(32));
		awaitSwitch(second);
		assertTrue("A new generation serves.", generations() > generation);
		assertEquals(List.of("Iota before the gap."), texts(second, statement, "text"));
	}

	/**
	 * A generation written for another database - its watermark revision has another date here, as
	 * after the database was replaced - is not used: a new generation is built from the objects of
	 * this database.
	 */
	public void testGenerationOfAnotherDatabaseIsNotUsed() throws IOException {
		SearchIndex first = start(CONFIG, HashingEmbedder.create(32));
		TLObject statement = committed(() -> create(STATEMENT, Map.of("text", "Lambda in this database.")));
		await(first);
		int generation = generations();
		stop(first);

		try (IndexGeneration gen = IndexGeneration.open(new Generations(_dir).path(generation))) {
			Map<String, String> data = new HashMap<>(gen.commitData());
			assertNotNull("The generation knows the date of its revision.", data.get(IndexSync.REVISION_DATE));
			data.put(IndexSync.REVISION_DATE, "1");
			gen.commit(data);
		}

		SearchIndex second = start(CONFIG, HashingEmbedder.create(32));
		awaitSwitch(second);
		assertTrue("A new generation serves.", generations() > generation);
		assertFalse("The foreign generation is deleted.", new Generations(_dir).numbers().contains(generation));
		assertEquals(List.of("Lambda in this database."), texts(second, statement, "text"));
	}

	/**
	 * Another chunking changes the fingerprint: a new generation is built and switched to, and it
	 * reuses every vector of the old one for the chunks that stay the same.
	 */
	public void testChangedConfigurationBuildsWithoutEmbedding() throws IOException {
		SearchIndex first = start(CONFIG, HashingEmbedder.create(32));
		TLObject risk = committed(() -> create(STATEMENT, Map.of("text", "Kappa risk text.", "kind", kind("RISK"))));
		await(first);
		int generation = generations();
		stop(first);

		HashingEmbedder embedder = HashingEmbedder.create(32);
		SearchIndex second = start(OTHER_CHUNKING, embedder);
		awaitSwitch(second);

		assertTrue("A new generation serves.", generations() > generation);
		assertFalse("The old generation is deleted.", new Generations(_dir).numbers().contains(generation));
		assertEquals("No chunk is embedded again.", 0, embedder.texts());
		assertEquals(List.of("Kappa risk text."), texts(second, risk, "text"));
		assertTrue(search(second, "Kappa", IndexFilter.NONE).contains(ObjectIds.idOf(risk)));
	}

	/**
	 * While a generation is built for another model, the serving one follows the commits with words
	 * only: the vectors of the new model - here of another length - never go into it.
	 */
	public void testModelChangeKeepsTheServingGenerationCurrent() throws IOException {
		SearchIndex first = start(CONFIG, HashingEmbedder.create(32));
		committed(() -> create(STATEMENT, Map.of("text", "Mu before the model change.")));
		await(first);
		stop(first);

		TLObject later = committed(() -> create(STATEMENT, Map.of("text", "Nu after the model change.")));
		SearchIndex second = start(CONFIG, HashingEmbedder.create("other", 16));
		awaitSwitch(second);
		assertEquals(List.of("Nu after the model change."), texts(second, later, "text"));
		assertTrue(second.status().meaning());
	}

	/**
	 * A commit that adds an indexed class to the model builds a new generation that holds its
	 * objects; deleting one of its attributes builds a new generation again, in which the objects of
	 * the class are indexed by their other attributes, also when they change afterwards.
	 */
	public void testModelChangeBuildsANewGeneration() throws IOException {
		SearchIndex index = start(CONFIG, HashingEmbedder.create(32));
		await(index);
		String before = index.sync().fingerprint();
		TLModule module = createNotes(Map.of("title", "tl.core:String", "body", "tl.core:String"));
		List<TLObject> notes = new ArrayList<>();
		try {
			TLClass noteType = (TLClass) module.getType("Note");
			String withNotes = awaitModel(index, before);
			assertNotNull(index.types().forClass(noteType));
			TLObject note = note(noteType, Map.of("title", "Omicron title", "body", "Omicron body"));
			notes.add(note);
			awaitSwitch(index);
			int generation = generations();
			assertEquals(List.of("Omicron body"), texts(index, note, "body"));

			committed(() -> {
				deletePart(noteType.getPart("body"));
				return null;
			});
			awaitModel(index, withNotes);
			awaitSwitch(index);
			assertTrue("A new generation serves.", generations() > generation);
			assertEquals(List.of(), texts(index, note, "body"));
			assertEquals(List.of("Omicron title"), texts(index, note, "title"));

			committed(() -> {
				update(note, Map.of("title", "Omicron changed title"));
				return null;
			});
			TLObject later = note(noteType, Map.of("title", "Omicron later title"));
			notes.add(later);
			await(index);
			assertEquals(List.of("Omicron changed title"), texts(index, note, "title"));
			assertEquals(List.of("Omicron later title"), texts(index, later, "title"));
		} finally {
			deleteModule(module, notes);
		}
	}

	/**
	 * When the new generation for a changed model cannot be created, the worker tries it again
	 * instead of serving the generation of the former model forever.
	 */
	public void testFailedGenerationForModelChangeIsRepeated() throws IOException {
		SearchIndex index = start(CONFIG, HashingEmbedder.create(32));
		await(index);
		String before = index.sync().fingerprint();
		int generation = generations();
		Path blocked = new Generations(_dir).path(generation + 1);
		Files.createFile(blocked);
		TLModule module = createNotes(Map.of("title", "tl.core:String"));
		List<TLObject> notes = new ArrayList<>();
		try {
			long deadline = System.currentTimeMillis() + WAIT;
			while (index.sync().status().lastError() == null && System.currentTimeMillis() < deadline) {
				index.awaitProgress(50);
			}
			assertNotNull("The generation cannot be created.", index.sync().status().lastError());
			Files.delete(blocked);

			awaitModel(index, before);
			awaitSwitch(index);
			assertTrue("A new generation serves.", generations() > generation);
			TLObject note = note((TLClass) module.getType("Note"), Map.of("title", "Sigma title"));
			notes.add(note);
			await(index);
			assertEquals(List.of("Sigma title"), texts(index, note, "title"));
		} finally {
			if (Files.isRegularFile(blocked)) {
				Files.delete(blocked);
			}
			deleteModule(module, notes);
		}
	}

	/**
	 * Indexed classes computed before an attribute was deleted leave the attribute out instead of
	 * failing on it: the other attributes of an object still give its chunks.
	 */
	public void testDeletedAttributeIsSkipped() throws IOException {
		SearchIndex index = start(CONFIG, HashingEmbedder.create(32));
		await(index);
		String before = index.sync().fingerprint();
		TLModule module = createNotes(
			Map.of("title", "tl.core:String", "body", "tl.core:String", "flag", "tl.core:Boolean"));
		List<TLObject> notes = new ArrayList<>();
		try {
			TLClass noteType = (TLClass) module.getType("Note");
			awaitModel(index, before);
			IndexedClass stale = index.types().forClass(noteType);
			assertNotNull(stale.part("body"));
			assertNotNull(stale.filter("flag"));
			TLObject note = note(noteType, Map.of("title", "Pi title", "body", "Pi body", "flag", Boolean.TRUE));
			notes.add(note);
			committed(() -> {
				deletePart(noteType.getPart("body"));
				deletePart(noteType.getPart("flag"));
				return null;
			});

			assertNull(stale.part("body"));
			assertNull(stale.filter("flag"));
			IndexedClass.Content content = stale.content(note, Chunker.of(1000, 0), 10_000);
			assertEquals(List.of("Pi title"), content.chunks().stream().map(chunk -> chunk.chunk().text()).toList());
			assertFalse(content.keywords().containsKey("flag"));
		} finally {
			deleteModule(module, notes);
		}
	}

	/**
	 * An embedder that cannot be created keeps the index of its model: it serves and follows the
	 * commits with words only, and when the embedder is back only the chunks changed meanwhile are
	 * embedded.
	 */
	public void testUnavailableEmbedderKeepsTheIndex() throws IOException {
		SearchIndex first = start(CONFIG, HashingEmbedder.create(32));
		committed(() -> create(STATEMENT, Map.of("text", "Xi while the model loads.")));
		await(first);
		int generation = generations();
		stop(first);

		SearchIndex withoutModel = start(WITH_EMBEDDER, null);
		TLObject changed = committed(() -> create(STATEMENT, Map.of("text", "Omicron while the model is missing.")));
		await(withoutModel);
		assertFalse("Nothing is built.", withoutModel.sync().building());
		assertEquals("The index of the model serves.", generation, generations());
		assertEquals(List.of("Omicron while the model is missing."), texts(withoutModel, changed, "text"));
		stop(withoutModel);

		HashingEmbedder embedder = HashingEmbedder.create(32);
		SearchIndex back = start(CONFIG, embedder);
		awaitSwitch(back);
		assertEquals("Only the chunk written without a vector is embedded.", 1, embedder.texts());
	}

	/**
	 * A text changed while the embedder is missing is followed with words only; when the embedder
	 * is back, a new generation embeds that text, and a search by meaning finds the object.
	 */
	public void testTextChangedWithoutEmbedderIsEmbeddedWhenItIsBack() throws Exception {
		SearchIndex first = start(CONFIG, HashingEmbedder.create(32));
		TLObject statement = committed(() -> create(STATEMENT, Map.of("text", "Kappa before the model is gone.")));
		await(first);
		int generation = generations();
		stop(first);

		SearchIndex withoutModel = start(WITH_EMBEDDER, null);
		committed(() -> {
			update(statement, Map.of("text", "Lambda turbines hum quietly."));
			return null;
		});
		await(withoutModel);
		assertEquals("The index of the model follows the change.", generation, generations());
		assertEquals(List.of("Lambda turbines hum quietly."), texts(withoutModel, statement, "text"));
		assertNull("The changed text is written without a vector.",
			textChunk(withoutModel, statement).vectorKey());
		stop(withoutModel);

		HashingEmbedder embedder = HashingEmbedder.create(32);
		SearchIndex back = start(CONFIG, embedder);
		assertTrue("A new generation is built for the text without a vector.", back.sync().building());
		awaitSwitch(back);
		assertTrue("A new generation serves.", generations() > generation);
		List<String> embedded = embedder.embedded();
		assertEquals("Only the chunk written without a vector is embedded: " + embedded, 1, embedded.size());
		assertTrue("The embedded passage is the changed text: " + embedded,
			embedded.get(0).endsWith("Lambda turbines hum quietly."));
		StoredChunk chunk = textChunk(back, statement);
		assertNotNull("The changed text has a vector now.", chunk.vectorKey());
		assertTrue("The index searches by meaning.", back.sync().servesVectors());

		float[] query = embedder.embedQuery("Lambda turbines hum quietly.");
		List<HybridSearch.ObjectHit> hits = back.sync().withServing(serving -> serving.index().search(searcher -> {
			HybridSearch.Result result = HybridSearch.search(searcher,
				new HybridSearch.Request(null, query, IndexFilter.NONE, 50, 2_000, 4, Rrf.DEFAULT, 0f));
			return result.hits();
		}));
		assertTrue("A search by meaning finds the object: " + hits, hits.stream()
			.anyMatch(hit -> hit.object().equals(ObjectIds.idOf(statement)) && hit.meaningRank() > 0));
	}

	private static StoredChunk textChunk(SearchIndex index, TLObject object) throws IOException {
		return chunks(index, ObjectIds.idOf(object)).stream()
			.filter(chunk -> chunk.attribute().equals("text"))
			.findFirst()
			.orElseThrow();
	}

	/**
	 * An object whose content cannot be computed - here a derived attribute fails - does not stop
	 * the index: it is left out, the others are indexed.
	 */
	public void testFailingObjectDoesNotStopTheIndex() throws IOException {
		SearchIndex index = start(CONFIG, HashingEmbedder.create(32));
		committed(() -> create(STATEMENT, Map.of("text", "Poison pill.")));
		TLObject good = committed(() -> create(STATEMENT, Map.of("text", "Pi is indexed.")));
		await(index);
		assertEquals(List.of("Pi is indexed."), texts(index, good, "text"));
	}

	/**
	 * A built generation switches although every commit of the worker is followed by another commit
	 * of the application.
	 */
	public void testSwitchUnderSteadyCommits() throws IOException {
		SearchIndex first = start(CONFIG, HashingEmbedder.create(32));
		committed(() -> create(STATEMENT, Map.of("text", "Rho before the switch.")));
		await(first);
		stop(first);

		SearchIndex second = new SearchIndex(config(OTHER_CHUNKING), HashingEmbedder.create(32), _dir,
			PersistencyLayer.getKnowledgeBase());
		AtomicInteger commits = new AtomicInteger();
		second.sync().setBeforeCommit(() -> {
			if (commits.incrementAndGet() > 200) {
				return;
			}
			Thread other = new Thread(() -> ThreadContext.inSystemContext(TestIndexSync.class,
				() -> committed(() -> create(STATEMENT, Map.of("text", "Sigma meanwhile.")))));
			other.start();
			try {
				other.join();
			} catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
		});
		second.start();
		_open.add(second);
		long deadline = System.currentTimeMillis() + WAIT;
		while (second.sync().building() && commits.get() <= 200 && System.currentTimeMillis() < deadline) {
			second.awaitRevision(Long.MAX_VALUE, 100);
		}
		assertFalse("The new generation took over.", second.sync().building());
		assertTrue("It took over while the application committed.", commits.get() <= 200);
	}

	/**
	 * A rebuild builds a new generation while the current one serves; afterwards the new one serves
	 * every object, and the vectors of unchanged texts are taken over instead of embedded again.
	 */
	public void testRebuildBuildsANewGeneration() throws IOException {
		HashingEmbedder embedder = HashingEmbedder.create(32);
		SearchIndex index = start(CONFIG, embedder);
		TLObject statement = committed(() -> create(STATEMENT, Map.of("text", "Upsilon before the rebuild.")));
		await(index);
		int generation = generations();
		int embedded = embedder.texts();

		index.rebuild();
		assertTrue("The rebuild shows at once.", index.status().rebuilding());
		assertEquals("The current generation goes on serving.", List.of("Upsilon before the rebuild."),
			texts(index, statement, "text"));
		awaitSwitch(index);

		assertFalse(index.status().rebuilding());
		assertTrue("A new generation serves.", generations() > generation);
		assertEquals(List.of("Upsilon before the rebuild."), texts(index, statement, "text"));
		assertTrue(index.status().indexedRevision() >= lastRevision());
		assertEquals("No text is embedded again.", embedded, embedder.texts());
	}

	/**
	 * A rebuild interrupted by a stop goes on at the next start instead of being dropped.
	 */
	public void testRebuildContinuesAfterRestart() throws IOException, InterruptedException {
		SearchIndex first = start(CONFIG, HashingEmbedder.create(32));
		committed(() -> create(STATEMENT, Map.of("text", "Phi before the interrupted rebuild.")));
		await(first);
		int generation = generations();
		AtomicInteger buildCommits = new AtomicInteger();
		AtomicInteger crashes = new AtomicInteger();
		first.sync().setBeforeCommit(() -> {
			if (first.sync().building() && buildCommits.incrementAndGet() > 1) {
				crashes.incrementAndGet();
				throw new IllegalStateException("Simulated crash during the rebuild.");
			}
		});
		first.rebuild();
		long deadline = System.currentTimeMillis() + WAIT;
		while (crashes.get() == 0 && System.currentTimeMillis() < deadline) {
			first.awaitProgress(100);
		}
		assertTrue("The rebuild started and was interrupted.", crashes.get() > 0);
		stop(first);

		SearchIndex second = start(CONFIG, HashingEmbedder.create(32));
		assertTrue("The rebuild goes on.", second.status().rebuilding());
		awaitSwitch(second);
		assertTrue("The rebuilt generation serves.", generations() > generation);
	}

	/**
	 * A build holds one batch of objects at a time: the same for 200 and for 2,000 objects.
	 */
	public void testBuildIsBounded() throws IOException {
		int small = largestBatchOfBuild(200);
		int large = largestBatchOfBuild(2_000);
		assertEquals(16, small);
		assertEquals("The batch does not grow with the data.", small, large);
	}

	private int largestBatchOfBuild(int objects) throws IOException {
		committed(() -> {
			for (int i = 0; i < objects; i++) {
				create(STATEMENT, Map.of("text", "Lambda statement number " + i + "."));
			}
			return null;
		});
		Path dir = IndexFixture.tempDir("tl-search-bounded");
		try {
			SearchIndex index = new SearchIndex(config(CONFIG), HashingEmbedder.create(32), dir,
				PersistencyLayer.getKnowledgeBase());
			index.start();
			try {
				assertTrue(index.awaitRevision(lastRevision(), WAIT));
				return index.sync().largestBatch();
			} finally {
				index.stop();
			}
		} finally {
			IndexFixture.deleteRecursively(dir);
		}
	}

	/**
	 * Waits until the index has computed the indexed classes of a changed model.
	 *
	 * @param previous
	 *        The fingerprint before the change.
	 * @return The new fingerprint.
	 */
	private static String awaitModel(SearchIndex index, String previous) {
		long deadline = System.currentTimeMillis() + WAIT;
		while (previous.equals(index.sync().fingerprint()) && System.currentTimeMillis() < deadline) {
			index.awaitProgress(100);
		}
		String fingerprint = index.sync().fingerprint();
		assertFalse("The index follows the change of the model.", previous.equals(fingerprint));
		return fingerprint;
	}

	/**
	 * Deletes the given objects and then the given module of the model.
	 */
	private static void deleteModule(TLModule module, List<TLObject> objects) {
		committed(() -> {
			for (TLObject object : objects) {
				if (object.tValid()) {
					object.tDelete();
				}
			}
			deletePart(module);
			return null;
		});
	}

	private static void deletePart(TLModelPart part) {
		try {
			TLModelUtil.deleteRecursive(part);
		} catch (KnowledgeBaseException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * Creates the module {@link #DYNAMIC_MODULE} with an indexed class {@code Note} having the given
	 * attributes.
	 */
	private static TLModule createNotes(Map<String, String> attributes) {
		return committed(() -> {
			TLModule result = TLModelUtil.addModule(ModelService.getApplicationModel(), DYNAMIC_MODULE);
			TLClass note = TLModelUtil.addClass(result, "Note");
			for (Map.Entry<String, String> attribute : attributes.entrySet()) {
				TLModelUtil.addProperty(note, attribute.getKey(), TLModelUtil.findType(attribute.getValue()));
			}
			return result;
		});
	}

	/**
	 * Creates a note with the given values.
	 */
	private static TLObject note(TLClass type, Map<String, Object> values) {
		return committed(() -> {
			TLObject result = ModelService.getInstance().getFactory().createObject(type, null);
			update(result, values);
			return result;
		});
	}

	private SearchIndex start(String xml, HashingEmbedder embedder) throws IOException {
		SearchIndex index = new SearchIndex(config(xml), embedder, _dir, PersistencyLayer.getKnowledgeBase());
		index.start();
		_open.add(index);
		return index;
	}

	private void stop(SearchIndex index) {
		index.stop();
		_open.remove(index);
	}

	private static SearchIndexConfig config(String xml) {
		return read(SearchIndexConfig.class, "index", xml);
	}

	private static void await(SearchIndex index) {
		assertTrue("The index catches up.", index.awaitRevision(lastRevision(), WAIT));
	}

	private static void awaitSwitch(SearchIndex index) {
		long deadline = System.currentTimeMillis() + WAIT;
		while (index.sync().building() && System.currentTimeMillis() < deadline) {
			index.awaitRevision(Long.MAX_VALUE, 100);
		}
		assertFalse("The new generation took over.", index.sync().building());
		await(index);
	}

	private static String label(TLObject object) {
		return MetaLabelProvider.INSTANCE.getLabel(object);
	}

	private static long lastRevision() {
		return PersistencyLayer.getKnowledgeBase().getHistoryManager().getLastRevision();
	}

	private int generations() {
		List<Integer> numbers = new Generations(_dir).numbers();
		return numbers.get(numbers.size() - 1);
	}

	private static List<StoredChunk> chunks(SearchIndex index, String id) throws IOException {
		return index.sync().withServing(serving -> serving.index().chunksOf(id));
	}

	/**
	 * The texts of the chunks of the given attribute of the given object.
	 */
	private static List<String> texts(SearchIndex index, TLObject object, String attribute) throws IOException {
		List<String> result = new ArrayList<>();
		for (StoredChunk chunk : chunks(index, ObjectIds.idOf(object))) {
			if (chunk.attribute().equals(attribute)) {
				result.add(chunk.text());
			}
		}
		return result;
	}

	private static List<String> search(SearchIndex index, String words, IndexFilter filter) throws IOException {
		return index.sync().withServing(serving -> serving.index().search(searcher -> {
			HybridSearch.Result result = HybridSearch.search(searcher, new HybridSearch.Request(
				HybridSearch.words(serving.index().analyzer(), words), null, filter, 50, 2_000, 4, Rrf.DEFAULT, 0f));
			return result.hits().stream().map(HybridSearch.ObjectHit::object).toList();
		}));
	}

	/** The knowledge base with the test model and its access configuration. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(new TestSuite(TestIndexSync.class),
			ModelService.Module.INSTANCE, SecurityConfigurationService.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
