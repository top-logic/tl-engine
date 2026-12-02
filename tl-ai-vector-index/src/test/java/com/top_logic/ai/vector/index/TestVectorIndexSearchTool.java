/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.vector.index;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.representation.AgentRepresentation;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingMatch;

/**
 * Tests the result of {@link VectorIndexSearchTool}: a hit whose type has an
 * {@link AgentRepresentation} carries its brief description, a hit of another type does not.
 */
public class TestVectorIndexSearchTool extends BasicTestCase {

	private static final String NOTE = "test.aivector:Note";

	private static final String PLAIN = "test.aivector:Plain";

	private static final String NAME = "name";

	/** Only the hit with a representation has a brief description. */
	public void testBriefOfHit() throws ParseException {
		TLObject note = newObject(NOTE, "Meeting");
		TLObject plain = newObject(PLAIN, "Other");

		VectorReadFilter.Hits hits = new VectorReadFilter.Hits(List.of(hit(note), hit(plain)), true);
		String json = VectorIndexSearchTool.buildResultJson("meeting", hits,
			ReadFilter.forSecurity(ModelSecurity.UNCHECKED));

		JSONArray results = (JSONArray) ((JSONObject) new JSONParser().parse(json)).get("results");
		assertEquals(2, results.size());
		assertEquals("Note: " + MetaLabelProvider.INSTANCE.getLabel(note),
			((JSONObject) results.get(0)).get(VectorIndexSearchTool.BRIEF));
		assertFalse(json, ((JSONObject) results.get(1)).containsKey(VectorIndexSearchTool.BRIEF));
	}

	private static VectorReadFilter.Hit hit(TLObject source) {
		EmbeddingMatch<TextSegment> match = new EmbeddingMatch<>(Double.valueOf(0.5), ReadFilter.idOf(source),
			Embedding.from(new float[] { 1f }), TextSegment.from("chunk"));
		return new VectorReadFilter.Hit(match, source);
	}

	private static TLObject newObject(String type, String name) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			TLObject result =
				ModelService.getInstance().getFactory().createObject((TLClass) TLModelUtil.findType(type), null);
			result.tUpdateByName(NAME, name);
			tx.commit();
			return result;
		}
	}

	/**
	 * The model with the test types.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestVectorIndexSearchTool.class), ModelService.Module.INSTANCE));
	}
}
