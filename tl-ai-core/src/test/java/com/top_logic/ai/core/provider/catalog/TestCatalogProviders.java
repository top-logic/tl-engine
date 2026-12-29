/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import junit.framework.TestCase;

/**
 * Tests the {@link CatalogProvider}s {@link ModelsDevFetcher} reads from the models.dev catalog.
 */
public class TestCatalogProviders extends TestCase {

	/**
	 * A provider of the bundled snapshot with an OpenAI-compatible API names its API interface,
	 * base URL and credential variable.
	 */
	public void testSnapshotProviderWithBaseUrl() {
		CatalogProvider hetzner = snapshot().get("hetzner");

		assertNotNull("The snapshot lists the provider.", hetzner);
		assertEquals("hetzner", hetzner.id());
		assertEquals("Hetzner", hetzner.name());
		assertEquals("@ai-sdk/openai-compatible", hetzner.npm());
		assertEquals("https://inference.hetzner.com/v1", hetzner.api());
		assertEquals(List.of("HETZNER_API_KEY"), hetzner.env());
		assertNotNull(hetzner.doc());
		assertFalse(hetzner.models().isEmpty());
	}

	/**
	 * A first-party provider of the bundled snapshot has no base URL in the catalog.
	 */
	public void testSnapshotProviderWithoutBaseUrl() {
		CatalogProvider anthropic = snapshot().get("anthropic");

		assertEquals("@ai-sdk/anthropic", anthropic.npm());
		assertNull(anthropic.api());
		assertEquals(List.of("ANTHROPIC_API_KEY"), anthropic.env());
		assertNotNull(anthropic.model("claude-sonnet-5-5"));
		assertTrue(anthropic.model("claude-sonnet-5-5").isChat());
	}

	/**
	 * The chat models of a provider leave out its embedding models, which the catalog marks by
	 * their type although it lists text as their output.
	 */
	public void testChatModelsLeaveOutEmbeddings() {
		CatalogProvider openai = snapshot().get("openai");

		CatalogModel embedding = openai.model("text-embedding-3-small");
		assertNotNull("The snapshot lists the embedding model.", embedding);
		assertEquals("embedding", embedding.type());
		assertFalse(embedding.isChat());

		List<String> chat = openai.chatModels().stream().map(CatalogModel::id).toList();
		assertFalse(chat.contains("text-embedding-3-small"));
		assertFalse(chat.isEmpty());
		assertTrue(chat.size() < openai.models().size());
		for (CatalogModel model : openai.chatModels()) {
			assertTrue(model.id(), model.type() == null || ModelsDevFetcher.CHAT_MODEL_TYPE.equals(model.type()));
		}
	}

	/**
	 * A model explicitly typed as chat model is one, a model of another type is none.
	 */
	public void testModelTypes() throws IOException {
		CatalogProvider provider = ModelsDevFetcher.parseCatalogProvider("p", """
			{
			  "id": "p",
			  "name": "P",
			  "npm": "@ai-sdk/openai-compatible",
			  "api": "https://p.example/v1",
			  "env": ["P_KEY", "P_ORG"],
			  "doc": null,
			  "models": {
			    "untyped": {"id": "untyped", "name": "Untyped", "limit": {"context": 1000}},
			    "chat": {"id": "chat", "type": "chat"},
			    "speech": {"id": "speech", "type": "speech"},
			    "rerank": {"id": "rerank", "type": "reranking"}
			  }
			}
			""");

		assertEquals("P", provider.name());
		assertEquals(List.of("P_KEY", "P_ORG"), provider.env());
		assertNull(provider.doc());
		assertEquals(List.of("untyped", "chat", "speech", "rerank"),
			provider.models().stream().map(CatalogModel::id).toList());
		assertEquals("Untyped", provider.model("untyped").name());
		assertNull(provider.model("chat").name());
		assertEquals(List.of("untyped", "chat"), provider.chatModels().stream().map(CatalogModel::id).toList());
	}

	/**
	 * A provider entry without the optional fields is read with the ID as name.
	 */
	public void testMinimalProvider() throws IOException {
		CatalogProvider provider = ModelsDevFetcher.parseCatalogProvider("bare", "{}");

		assertEquals("bare", provider.id());
		assertEquals("bare", provider.name());
		assertNull(provider.npm());
		assertNull(provider.api());
		assertEquals(List.of(), provider.env());
		assertEquals(List.of(), provider.models());
	}

	/**
	 * Text that is no provider entry is refused.
	 */
	public void testBrokenProvider() {
		for (String broken : List.of("{\"models\": ", "<html>login</html>", "{} {}", "{\"env\": \"X\"}")) {
			try {
				ModelsDevFetcher.parseCatalogProvider("p", broken);
				fail("Must not be readable: " + broken);
			} catch (IOException ex) {
				// Expected.
			}
		}
	}

	/**
	 * The providers of a whole catalog are those of its entries, in its order, read alike.
	 */
	public void testReadProviders() throws IOException {
		String json = """
			{
			  "b": {"name": "B", "npm": "@ai-sdk/openai", "models": {"m": {"id": "m"}}},
			  "a": {"name": "A", "npm": "@ai-sdk/anthropic"}
			}
			""";

		List<CatalogProvider> providers =
			ModelsDevFetcher.readProviders(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));

		assertEquals(List.of("b", "a"), providers.stream().map(CatalogProvider::id).toList());
		assertEquals(ModelsDevFetcher.parseCatalogProvider("b",
			"{\"name\": \"B\", \"npm\": \"@ai-sdk/openai\", \"models\": {\"m\": {\"id\": \"m\"}}}"),
			providers.get(0));
	}

	/**
	 * Every provider of the snapshot is read, with every model it lists.
	 */
	public void testSnapshotListsAllProviders() {
		List<CatalogProvider> providers = ModelsDevFetcher.loadSnapshotProviders();
		int models = providers.stream().mapToInt(p -> p.models().size()).sum();

		assertTrue("Providers: " + providers.size(), providers.size() > 100);
		assertTrue("Models: " + models, models > 1000);
	}

	private static Map<String, CatalogProvider> snapshot() {
		return ModelsDevFetcher.loadSnapshotProviders().stream()
			.collect(Collectors.toMap(CatalogProvider::id, Function.identity()));
	}
}
