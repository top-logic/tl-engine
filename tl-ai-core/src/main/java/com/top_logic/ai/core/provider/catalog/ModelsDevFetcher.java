/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.top_logic.basic.Logger;
import com.top_logic.basic.credential.HttpClients;
import com.top_logic.ai.core.provider.catalog.ModelInfo.InterleavedConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelCapabilities;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelCost;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelDates;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelLimits;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelModalities;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;
import com.top_logic.ai.core.provider.catalog.ModelInfo.TieredCost;
import com.top_logic.ai.core.provider.catalog.ModelInfo.TokenBudget;

import de.haumacher.msgbuf.io.Reader;
import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonToken;
import de.haumacher.msgbuf.server.io.ReaderAdapter;

/**
 * Fetches and parses model metadata from the models.dev catalog API.
 *
 * <p>
 * Given a map of catalog provider IDs to requested model IDs, this class reads the JSON catalog -
 * the bundled snapshot of it, or the entries of single providers - and extracts only the requested
 * entries into {@link ModelInfo} records. The entries are kept by provider: the same model may have
 * other limits, prices and options at another provider.
 * </p>
 *
 * <p>
 * The providers of the catalog are read into {@link CatalogProvider} records, see
 * {@link #readProviders(InputStream)}: the API interface, base URL and credential variables of each
 * provider, and the models it lists, without their metadata.
 * </p>
 *
 * <p>
 * A requested model is looked up under its name, then under its name with the suffix
 * {@link #DEFAULT_VERSION_SUFFIX}: the catalog lists the models of some providers only in that form
 * (e.g. {@code claude-sonnet-5-5@default} on Google Vertex AI), while the provider is configured with
 * the plain name. An entry under the plain name takes precedence. Either way the result is keyed by
 * the requested name.
 * </p>
 *
 * <p>
 * The catalog is read as a stream: providers and models that were not requested are skipped while
 * reading, so the catalog as a whole is never held in memory. A downloaded catalog is written to a
 * file, see {@link #download(String, Path, Duration)}.
 * </p>
 */
public final class ModelsDevFetcher {

	private static final String SNAPSHOT_RESOURCE = "models-dev-snapshot.json";

	/**
	 * Suffix of a catalog key naming the default version of a model, see the class comment.
	 */
	public static final String DEFAULT_VERSION_SUFFIX = "@default";

	/**
	 * The prompt size above which the {@code context_over_200k} price list of the catalog applies.
	 */
	static final int CONTEXT_OVER_200K_THRESHOLD = 200_000;

	/**
	 * The {@code tier.type} of a {@code cost.tiers} entry whose {@code tier.size} is a prompt size.
	 */
	private static final String CONTEXT_TIER_TYPE = "context";

	/** Field of a provider entry of the catalog: the ID of the provider. */
	public static final String PROVIDER_ID = "id";

	/** Field of a provider entry of the catalog: the display name of the provider. */
	public static final String PROVIDER_NAME = "name";

	/** Field of a provider entry of the catalog: the AI SDK package, the API interface. */
	public static final String PROVIDER_NPM = "npm";

	/** Field of a provider entry of the catalog: the base URL of the API. */
	public static final String PROVIDER_API = "api";

	/** Field of a provider entry of the catalog: the names of the credential variables, a list. */
	public static final String PROVIDER_ENV = "env";

	/** Field of a provider entry of the catalog: the URL of the documentation. */
	public static final String PROVIDER_DOC = "doc";

	/** Field of a provider entry of the catalog: the models by their IDs, an object. */
	public static final String PROVIDER_MODELS = "models";

	/** Field of a model entry of the catalog: the ID of the model. */
	public static final String MODEL_ID = "id";

	/** Field of a model entry of the catalog: the display name of the model. */
	public static final String MODEL_NAME = "name";

	/**
	 * Field of a model entry of the catalog: the kind of model; absent for a chat model.
	 *
	 * @see CatalogModel#isChat()
	 */
	public static final String MODEL_TYPE = "type";

	/**
	 * The value of {@link #MODEL_TYPE} marking a chat model explicitly.
	 */
	public static final String CHAT_MODEL_TYPE = "chat";

	/**
	 * Field of a model entry of the catalog: how the reasoning of the model can be controlled, a list
	 * of objects with a {@link #REASONING_OPTION_TYPE}.
	 *
	 * @see ReasoningOptions
	 */
	private static final String REASONING_OPTIONS = "reasoning_options";

	/** Field of an entry of {@link #REASONING_OPTIONS}: the kind of control. */
	private static final String REASONING_OPTION_TYPE = "type";

	/** Field of an entry of {@link #REASONING_OPTIONS}: the levels of an {@link #EFFORT_OPTION}. */
	private static final String REASONING_OPTION_VALUES = "values";

	/** Field of an entry of {@link #REASONING_OPTIONS}: the least budget of a {@link #BUDGET_OPTION}. */
	private static final String REASONING_OPTION_MIN = "min";

	/** Field of an entry of {@link #REASONING_OPTIONS}: the greatest budget of a {@link #BUDGET_OPTION}. */
	private static final String REASONING_OPTION_MAX = "max";

	/** {@link #REASONING_OPTION_TYPE} of a model whose reasoning can be switched on and off. */
	private static final String TOGGLE_OPTION = "toggle";

	/** {@link #REASONING_OPTION_TYPE} of a model that accepts effort levels. */
	private static final String EFFORT_OPTION = "effort";

	/** {@link #REASONING_OPTION_TYPE} of a model that accepts a token budget for its reasoning. */
	private static final String BUDGET_OPTION = "budget_tokens";

	private ModelsDevFetcher() {
		// Utility class.
	}

	/**
	 * Downloads the catalog from the given URL into the given file.
	 *
	 * <p>
	 * The whole exchange - name resolution, connect, headers and body - must complete within the
	 * given deadline. The body is written to the file while it arrives; it is never held in memory.
	 * When the deadline passes, the request is cancelled.
	 * </p>
	 *
	 * @param catalogUrl
	 *        The URL to fetch (e.g. "https://models.dev/api.json").
	 * @param target
	 *        The file to write the catalog to; replaced if it exists.
	 * @param deadline
	 *        The time the whole download may take.
	 * @throws IOException
	 *         If the catalog could not be downloaded within the deadline; the message says why.
	 * @throws InterruptedException
	 *         If the calling thread was interrupted while waiting; the request is cancelled.
	 */
	public static void download(String catalogUrl, Path target, Duration deadline)
			throws IOException, InterruptedException {
		HttpRequest request;
		try {
			request = HttpRequest.newBuilder()
				.uri(URI.create(catalogUrl))
				.GET()
				.timeout(deadline)
				.build();
		} catch (IllegalArgumentException ex) {
			throw new IOException("invalid catalog URL '" + catalogUrl + "'", ex);
		}
		// Ended with the download: the client is of no use to a later one.
		HttpClient client = HttpClient.newBuilder().connectTimeout(deadline).build();
		try {
			// The future completes when the last byte of the body is written, so that the deadline
			// of the wait covers the body as well. The JDK's request timeout alone ends when the
			// headers arrive.
			CompletableFuture<HttpResponse<Path>> exchange =
				client.sendAsync(request, HttpResponse.BodyHandlers.ofFile(target));
			HttpResponse<Path> response;
			try {
				response = exchange.get(deadline.toMillis(), TimeUnit.MILLISECONDS);
			} catch (TimeoutException ex) {
				throw new IOException(noAnswerWithin(deadline), ex);
			} catch (ExecutionException ex) {
				Throwable cause = ex.getCause();
				throw new IOException(cause.getMessage() != null ? cause.getMessage() : cause.toString(), cause);
			} finally {
				// Aborts an exchange that did not complete.
				exchange.cancel(true);
			}
			if (response.statusCode() != 200) {
				throw new IOException("HTTP " + response.statusCode());
			}
		} finally {
			// Not a plain close: that waits without bound for an exchange that ran into the
			// deadline.
			HttpClients.close(client);
		}
	}

	private static String noAnswerWithin(Duration deadline) {
		return "no complete answer within " + deadline.toSeconds() + " s";
	}

	/**
	 * Loads model metadata from the bundled snapshot resource.
	 *
	 * <p>
	 * A snapshot that cannot be read is reported as error and results in an empty catalog: the
	 * catalog is metadata, its absence must not prevent the start of the application.
	 * </p>
	 *
	 * @param requestedModels
	 *        Map of catalog provider ID to the set of model IDs to extract.
	 * @return The parsed {@link ModelInfo}s by catalog provider ID and model ID, for all requested
	 *         models the snapshot knows.
	 */
	public static Map<String, Map<String, ModelInfo>> loadSnapshot(Map<String, Set<String>> requestedModels) {
		try (InputStream in = ModelsDevFetcher.class.getResourceAsStream(SNAPSHOT_RESOURCE)) {
			if (in == null) {
				Logger.error("Bundled models.dev snapshot not found on classpath.", ModelsDevFetcher.class);
				return Map.of();
			}
			return loadSnapshot(in, requestedModels);
		} catch (IOException ex) {
			Logger.error("Failed to load bundled models.dev snapshot: " + ex.getMessage(), ex,
				ModelsDevFetcher.class);
			return Map.of();
		}
	}

	/**
	 * Reads model metadata from the given snapshot stream.
	 *
	 * <p>
	 * A snapshot that cannot be read is reported as error and results in an empty catalog.
	 * </p>
	 *
	 * @param in
	 *        The UTF-8 encoded models.dev JSON catalog. The stream is not closed.
	 * @param requestedModels
	 *        Map of catalog provider ID to the set of model IDs to extract.
	 * @return The parsed {@link ModelInfo}s by catalog provider ID and model ID, or an empty map if
	 *         the catalog could not be read.
	 */
	static Map<String, Map<String, ModelInfo>> loadSnapshot(InputStream in,
			Map<String, Set<String>> requestedModels) {
		Map<String, Map<String, ModelInfo>> result = new HashMap<>();
		try {
			parse(new ReaderAdapter(new InputStreamReader(in, StandardCharsets.UTF_8)), requestedModels, result);
			return result;
		} catch (IOException | RuntimeException ex) {
			Logger.error("Failed to read the bundled models.dev snapshot: " + ex.getMessage(), ex,
				ModelsDevFetcher.class);
			return Map.of();
		}
	}

	/**
	 * Parses the models.dev JSON catalog, extracting only the requested models.
	 *
	 * @param json
	 *        The raw JSON string from models.dev.
	 * @param requestedModels
	 *        Map of catalog provider ID to the set of model IDs to extract.
	 * @return The parsed {@link ModelInfo}s by catalog provider ID and model ID.
	 */
	public static Map<String, Map<String, ModelInfo>> parseJson(String json,
			Map<String, Set<String>> requestedModels) {
		Map<String, Map<String, ModelInfo>> result = new HashMap<>();
		try {
			parse(new StringR(json), requestedModels, result);
		} catch (Exception ex) {
			Logger.warn("Failed to parse models.dev JSON: " + ex.getMessage(), ModelsDevFetcher.class);
		}
		return result;
	}

	/**
	 * Parses the catalog read from the given reader into the given result map.
	 *
	 * <p>
	 * Providers and models that are not requested are skipped without building their values.
	 * </p>
	 *
	 * @param in
	 *        The JSON catalog. Not closed, the caller owns it.
	 */
	private static void parse(Reader in, Map<String, Set<String>> requestedModels,
			Map<String, Map<String, ModelInfo>> result) throws IOException {
		JsonReader reader = new JsonReader(in);
		reader.beginObject();
		while (reader.hasNext()) {
			String providerId = reader.nextName();
			Set<String> wantedModels = requestedModels.get(providerId);
			if (wantedModels == null) {
				reader.skipValue();
				continue;
			}
			Map<String, ModelInfo> models = new HashMap<>();
			parseProvider(reader, wantedModels, models);
			if (!models.isEmpty()) {
				result.put(providerId, models);
			}
		}
		reader.endObject();
	}

	/**
	 * Parses the entry of one provider of the catalog, extracting only the requested models.
	 *
	 * @param providerJson
	 *        The JSON object the catalog lists under the ID of the provider.
	 * @param wantedModels
	 *        The model IDs to extract.
	 * @return Map of model ID to parsed {@link ModelInfo}.
	 * @throws IOException
	 *         If the text is not a readable provider entry.
	 */
	public static Map<String, ModelInfo> parseProvider(String providerJson, Set<String> wantedModels)
			throws IOException {
		Map<String, ModelInfo> result = new HashMap<>();
		try {
			JsonReader reader = new JsonReader(new StringR(providerJson));
			parseProvider(reader, wantedModels, result);
			if (reader.peek() != JsonToken.END_DOCUMENT) {
				throw new IOException("text after the provider entry");
			}
		} catch (RuntimeException ex) {
			throw new IOException(ex.getMessage(), ex);
		}
		return result;
	}

	private static void parseProvider(JsonReader reader, Set<String> wantedModels, Map<String, ModelInfo> result)
			throws IOException {
		reader.beginObject();
		while (reader.hasNext()) {
			String field = reader.nextName();
			if (PROVIDER_MODELS.equals(field)) {
				parseModelsObject(reader, wantedModels, result);
			} else {
				reader.skipValue();
			}
		}
		reader.endObject();
	}

	private static void parseModelsObject(JsonReader reader, Set<String> wantedModels, Map<String, ModelInfo> result)
			throws IOException {
		Map<String, ModelInfo> exact = new HashMap<>();
		Map<String, ModelInfo> defaultVersions = new HashMap<>();
		reader.beginObject();
		while (reader.hasNext()) {
			String modelKey = reader.nextName();
			if (wantedModels.contains(modelKey)) {
				ModelInfo info = parseModelEntry(reader);
				if (info != null) {
					exact.put(modelKey, info);
				}
			} else if (modelKey.endsWith(DEFAULT_VERSION_SUFFIX)
				&& wantedModels.contains(modelName(modelKey))) {
				ModelInfo info = parseModelEntry(reader);
				if (info != null) {
					defaultVersions.put(modelName(modelKey), info);
				}
			} else {
				reader.skipValue();
			}
		}
		reader.endObject();

		for (Map.Entry<String, ModelInfo> entry : defaultVersions.entrySet()) {
			if (!exact.containsKey(entry.getKey())) {
				result.put(entry.getKey(), entry.getValue().withId(entry.getKey()));
			}
		}
		for (ModelInfo info : exact.values()) {
			result.put(info.id(), info);
		}
	}

	/**
	 * Loads the providers of the bundled snapshot.
	 *
	 * <p>
	 * A snapshot that cannot be read is reported as error and results in an empty list, see
	 * {@link #loadSnapshot(Map)}.
	 * </p>
	 *
	 * @return The providers of the snapshot, in the order of the catalog.
	 */
	public static List<CatalogProvider> loadSnapshotProviders() {
		try (InputStream in = ModelsDevFetcher.class.getResourceAsStream(SNAPSHOT_RESOURCE)) {
			if (in == null) {
				Logger.error("Bundled models.dev snapshot not found on classpath.", ModelsDevFetcher.class);
				return List.of();
			}
			return readProviders(in);
		} catch (IOException | RuntimeException ex) {
			Logger.error("Failed to read the providers of the bundled models.dev snapshot: " + ex.getMessage(), ex,
				ModelsDevFetcher.class);
			return List.of();
		}
	}

	/**
	 * Reads the providers of the given catalog.
	 *
	 * <p>
	 * Of each model only what {@link CatalogModel} describes is read; the metadata of the models is
	 * skipped.
	 * </p>
	 *
	 * @param in
	 *        The UTF-8 encoded models.dev JSON catalog. The stream is not closed.
	 * @return The providers of the catalog, in its order.
	 * @throws IOException
	 *         If the text is not a readable catalog.
	 */
	public static List<CatalogProvider> readProviders(InputStream in) throws IOException {
		List<CatalogProvider> result = new ArrayList<>();
		try {
			JsonReader reader = new JsonReader(new ReaderAdapter(new InputStreamReader(in, StandardCharsets.UTF_8)));
			reader.beginObject();
			while (reader.hasNext()) {
				String providerId = reader.nextName();
				result.add(parseCatalogProvider(reader, providerId));
			}
			reader.endObject();
		} catch (RuntimeException ex) {
			throw new IOException(ex.getMessage(), ex);
		}
		return result;
	}

	/**
	 * Parses the entry of one provider of the catalog into a {@link CatalogProvider}.
	 *
	 * @param providerId
	 *        The key the catalog lists the provider under.
	 * @param providerJson
	 *        The JSON object the catalog lists under the ID of the provider.
	 * @return The provider.
	 * @throws IOException
	 *         If the text is not a readable provider entry.
	 */
	public static CatalogProvider parseCatalogProvider(String providerId, String providerJson) throws IOException {
		try {
			JsonReader reader = new JsonReader(new StringR(providerJson));
			CatalogProvider result = parseCatalogProvider(reader, providerId);
			if (reader.peek() != JsonToken.END_DOCUMENT) {
				throw new IOException("text after the provider entry");
			}
			return result;
		} catch (RuntimeException ex) {
			throw new IOException(ex.getMessage(), ex);
		}
	}

	/**
	 * Parses the provider entry the given reader is positioned at.
	 *
	 * <p>
	 * The provider is identified by the key the catalog lists it under; the field
	 * {@link #PROVIDER_ID} repeats it and is not read.
	 * </p>
	 */
	private static CatalogProvider parseCatalogProvider(JsonReader reader, String providerId) throws IOException {
		String name = null;
		String npm = null;
		String api = null;
		List<String> env = List.of();
		String doc = null;
		List<CatalogModel> models = List.of();

		reader.beginObject();
		while (reader.hasNext()) {
			String field = reader.nextName();
			switch (field) {
				case PROVIDER_NAME:
					name = nextStringOrNull(reader);
					break;
				case PROVIDER_NPM:
					npm = nextStringOrNull(reader);
					break;
				case PROVIDER_API:
					api = nextStringOrNull(reader);
					break;
				case PROVIDER_ENV:
					env = parseStringArray(reader);
					break;
				case PROVIDER_DOC:
					doc = nextStringOrNull(reader);
					break;
				case PROVIDER_MODELS:
					models = parseCatalogModels(reader);
					break;
				default:
					reader.skipValue();
					break;
			}
		}
		reader.endObject();
		return new CatalogProvider(providerId, name, npm, api, env, doc, models);
	}

	private static List<CatalogModel> parseCatalogModels(JsonReader reader) throws IOException {
		List<CatalogModel> result = new ArrayList<>();
		reader.beginObject();
		while (reader.hasNext()) {
			String modelKey = reader.nextName();
			result.add(parseCatalogModel(reader, modelKey));
		}
		reader.endObject();
		return result;
	}

	/**
	 * Parses the model entry the given reader is positioned at, identified by the key the provider
	 * lists it under.
	 */
	private static CatalogModel parseCatalogModel(JsonReader reader, String modelKey) throws IOException {
		String name = null;
		String type = null;
		reader.beginObject();
		while (reader.hasNext()) {
			String field = reader.nextName();
			switch (field) {
				case MODEL_NAME:
					name = nextStringOrNull(reader);
					break;
				case MODEL_TYPE:
					type = nextStringOrNull(reader);
					break;
				default:
					reader.skipValue();
					break;
			}
		}
		reader.endObject();
		return new CatalogModel(modelKey, name, type);
	}

	private static String nextStringOrNull(JsonReader reader) throws IOException {
		if (reader.peek() == JsonToken.NULL) {
			reader.nextNull();
			return null;
		}
		return reader.nextString();
	}

	/**
	 * The model name a provider configuration uses for the model the catalog lists under the given
	 * key: the key without the {@link #DEFAULT_VERSION_SUFFIX}, if it has one.
	 */
	public static String modelNameOf(String modelKey) {
		return modelKey.endsWith(DEFAULT_VERSION_SUFFIX) ? modelName(modelKey) : modelKey;
	}

	/**
	 * The model name of a catalog key with the {@link #DEFAULT_VERSION_SUFFIX}.
	 */
	private static String modelName(String defaultVersionKey) {
		return defaultVersionKey.substring(0, defaultVersionKey.length() - DEFAULT_VERSION_SUFFIX.length());
	}

	private static ModelInfo parseModelEntry(JsonReader reader) throws IOException {
		String id = null;
		String family = null;
		String status = null;
		boolean reasoning = false;
		boolean toolCall = false;
		boolean temperature = false;
		boolean attachment = false;
		boolean structuredOutput = false;
		boolean openWeights = false;
		ModelModalities modalities = null;
		InterleavedConfig interleaved = null;
		ReasoningOptions reasoningOptions = null;

		double costInput = 0;
		double costOutput = 0;
		Double cacheRead = null;
		Double cacheWrite = null;
		Double costReasoning = null;
		Double inputAudio = null;
		Double outputAudio = null;
		List<TieredCost> tiers = List.of();

		ModelLimits limits = new ModelLimits(0, 0, 0);

		String knowledgeCutoff = null;
		String releaseDate = null;
		String lastUpdated = null;

		reader.beginObject();
		while (reader.hasNext()) {
			String field = reader.nextName();
			switch (field) {
				case MODEL_ID:
					id = reader.nextString();
					break;
				case "family":
					family = reader.nextString();
					break;
				case "status":
					status = reader.nextString();
					break;
				case "reasoning":
					reasoning = reader.nextBoolean();
					break;
				case "tool_call":
					toolCall = reader.nextBoolean();
					break;
				case "temperature":
					temperature = reader.nextBoolean();
					break;
				case "attachment":
					attachment = reader.nextBoolean();
					break;
				case "structured_output":
					structuredOutput = reader.nextBoolean();
					break;
				case "open_weights":
					openWeights = reader.nextBoolean();
					break;
				case "interleaved":
					interleaved = parseInterleaved(reader);
					break;
				case REASONING_OPTIONS:
					reasoningOptions = parseReasoningOptions(reader);
					break;
				case "knowledge":
					knowledgeCutoff = reader.nextString();
					break;
				case "release_date":
					releaseDate = reader.nextString();
					break;
				case "last_updated":
					lastUpdated = reader.nextString();
					break;
				case "modalities":
					modalities = parseModalities(reader);
					break;
				case "cost": {
					CostResult c = parseCost(reader);
					costInput = c.input;
					costOutput = c.output;
					cacheRead = c.cacheRead;
					cacheWrite = c.cacheWrite;
					costReasoning = c.reasoning;
					inputAudio = c.inputAudio;
					outputAudio = c.outputAudio;
					tiers = c.tiers;
					break;
				}
				case "limit":
					limits = parseLimits(reader);
					break;
				default:
					reader.skipValue();
					break;
			}
		}
		reader.endObject();

		if (id == null || limits.contextWindow() == 0) {
			return null;
		}

		ModelDates dates = (knowledgeCutoff != null || releaseDate != null || lastUpdated != null)
			? new ModelDates(knowledgeCutoff, releaseDate, lastUpdated)
			: null;

		return new ModelInfo(
			id,
			family,
			limits,
			new ModelCapabilities(reasoning, toolCall, temperature, attachment, structuredOutput, modalities,
				interleaved, reasoningOptions),
			new ModelCost(costInput, costOutput, cacheRead, cacheWrite, costReasoning, inputAudio, outputAudio,
				tiers),
			dates,
			openWeights,
			status);
	}

	/**
	 * Intermediate holder for parsed cost fields.
	 */
	private record CostResult(
			double input,
			double output,
			Double cacheRead,
			Double cacheWrite,
			Double reasoning,
			Double inputAudio,
			Double outputAudio,
			List<TieredCost> tiers) {}

	private static CostResult parseCost(JsonReader reader) throws IOException {
		double input = 0;
		double output = 0;
		Double cacheRead = null;
		Double cacheWrite = null;
		Double reasoning = null;
		Double inputAudio = null;
		Double outputAudio = null;
		TieredCost over200k = null;
		List<TieredCost> listedTiers = List.of();

		reader.beginObject();
		while (reader.hasNext()) {
			String field = reader.nextName();
			switch (field) {
				case "input":
					input = reader.nextDouble();
					break;
				case "output":
					output = reader.nextDouble();
					break;
				case "cache_read":
					cacheRead = reader.nextDouble();
					break;
				case "cache_write":
					cacheWrite = reader.nextDouble();
					break;
				case "reasoning":
					reasoning = reader.nextDouble();
					break;
				case "input_audio":
					inputAudio = reader.nextDouble();
					break;
				case "output_audio":
					outputAudio = reader.nextDouble();
					break;
				case "context_over_200k":
					over200k = parseTierPrices(reader, Integer.valueOf(CONTEXT_OVER_200K_THRESHOLD));
					break;
				case "tiers":
					listedTiers = parseTiers(reader);
					break;
				default:
					reader.skipValue();
					break;
			}
		}
		reader.endObject();

		// One tier per threshold: an entry of the tier list wins over context_over_200k.
		Map<Integer, TieredCost> byThreshold = new TreeMap<>();
		for (TieredCost tier : listedTiers) {
			byThreshold.putIfAbsent(Integer.valueOf(tier.threshold()), tier);
		}
		if (over200k != null) {
			byThreshold.putIfAbsent(Integer.valueOf(over200k.threshold()), over200k);
		}
		return new CostResult(input, output, cacheRead, cacheWrite, reasoning, inputAudio, outputAudio,
			List.copyOf(byThreshold.values()));
	}

	/**
	 * Reads the {@code tiers} list of a cost entry.
	 *
	 * <p>
	 * Only tiers of the type {@link #CONTEXT_TIER_TYPE} are kept: their size is the prompt size from
	 * which they apply. A tier of another type has no known meaning and is skipped.
	 * </p>
	 */
	private static List<TieredCost> parseTiers(JsonReader reader) throws IOException {
		List<TieredCost> result = new ArrayList<>();
		reader.beginArray();
		while (reader.hasNext()) {
			TieredCost tier = parseTierPrices(reader, null);
			if (tier != null) {
				result.add(tier);
			}
		}
		reader.endArray();
		return result;
	}

	/**
	 * Reads the prices of one tier.
	 *
	 * @param threshold
	 *        The prompt size from which the tier applies, or {@code null} to take it from the
	 *        entry's {@code tier} object.
	 * @return The tier, or {@code null} when the entry names no threshold of a known tier type.
	 */
	private static TieredCost parseTierPrices(JsonReader reader, Integer threshold) throws IOException {
		double input = 0;
		double output = 0;
		Double cacheRead = null;
		Double cacheWrite = null;
		Integer size = threshold;

		reader.beginObject();
		while (reader.hasNext()) {
			String field = reader.nextName();
			switch (field) {
				case "input":
					input = reader.nextDouble();
					break;
				case "output":
					output = reader.nextDouble();
					break;
				case "cache_read":
					cacheRead = reader.nextDouble();
					break;
				case "cache_write":
					cacheWrite = reader.nextDouble();
					break;
				case "tier":
					if (threshold == null) {
						size = parseContextTierSize(reader);
					} else {
						reader.skipValue();
					}
					break;
				default:
					reader.skipValue();
					break;
			}
		}
		reader.endObject();
		if (size == null) {
			return null;
		}
		return new TieredCost(size.intValue(), input, output, cacheRead, cacheWrite);
	}

	/**
	 * Reads the {@code tier} object of a {@code tiers} entry.
	 *
	 * @return The prompt size from which the tier applies, or {@code null} when the tier is not of
	 *         the type {@link #CONTEXT_TIER_TYPE} or names no size.
	 */
	private static Integer parseContextTierSize(JsonReader reader) throws IOException {
		String type = null;
		Integer size = null;
		reader.beginObject();
		while (reader.hasNext()) {
			String field = reader.nextName();
			switch (field) {
				case "type":
					type = reader.nextString();
					break;
				case "size":
					size = Integer.valueOf(reader.nextInt());
					break;
				default:
					reader.skipValue();
					break;
			}
		}
		reader.endObject();
		return CONTEXT_TIER_TYPE.equals(type) ? size : null;
	}

	private static ModelLimits parseLimits(JsonReader reader) throws IOException {
		int context = 0;
		int output = 0;
		int input = 0;

		reader.beginObject();
		while (reader.hasNext()) {
			String field = reader.nextName();
			switch (field) {
				case "context":
					context = reader.nextInt();
					break;
				case "output":
					output = reader.nextInt();
					break;
				case "input":
					input = reader.nextInt();
					break;
				default:
					reader.skipValue();
					break;
			}
		}
		reader.endObject();
		return new ModelLimits(context, output, input);
	}

	/**
	 * Parses the {@code "interleaved"} field which can be either a boolean {@code true} or an
	 * object like {@code {"field": "reasoning_content"}}.
	 */
	private static InterleavedConfig parseInterleaved(JsonReader reader) throws IOException {
		if (reader.peek() == JsonToken.BOOLEAN) {
			return reader.nextBoolean() ? new InterleavedConfig(null) : null;
		}
		// Object form: { "field": "reasoning_content" }
		String field = null;
		reader.beginObject();
		while (reader.hasNext()) {
			String key = reader.nextName();
			if ("field".equals(key)) {
				field = reader.nextString();
			} else {
				reader.skipValue();
			}
		}
		reader.endObject();
		return new InterleavedConfig(field);
	}

	/**
	 * Parses the field {@link #REASONING_OPTIONS}.
	 *
	 * <p>
	 * An option of an unknown type, and a value that is not of the expected form, say nothing about the
	 * controls this application knows and are skipped, so that an extension of the catalog does not
	 * make the entry unreadable.
	 * </p>
	 *
	 * @return The options, {@link ReasoningOptions#NONE} for an empty list; <code>null</code> if the
	 *         value is not a list, or if it lists only options that are skipped.
	 */
	private static ReasoningOptions parseReasoningOptions(JsonReader reader) throws IOException {
		if (reader.peek() != JsonToken.BEGIN_ARRAY) {
			reader.skipValue();
			return null;
		}
		List<String> levels = new ArrayList<>();
		boolean toggle = false;
		TokenBudget budget = null;
		boolean listed = false;

		reader.beginArray();
		while (reader.hasNext()) {
			listed = true;
			if (reader.peek() != JsonToken.BEGIN_OBJECT) {
				reader.skipValue();
				continue;
			}
			String type = null;
			List<String> values = List.of();
			Integer min = null;
			Integer max = null;
			reader.beginObject();
			while (reader.hasNext()) {
				switch (reader.nextName()) {
					case REASONING_OPTION_TYPE:
						type = stringOrSkip(reader);
						break;
					case REASONING_OPTION_VALUES:
						values = stringsOrSkip(reader);
						break;
					case REASONING_OPTION_MIN:
						min = intOrSkip(reader);
						break;
					case REASONING_OPTION_MAX:
						max = intOrSkip(reader);
						break;
					default:
						reader.skipValue();
						break;
				}
			}
			reader.endObject();

			if (EFFORT_OPTION.equals(type)) {
				levels.addAll(values);
			} else if (TOGGLE_OPTION.equals(type)) {
				toggle = true;
			} else if (BUDGET_OPTION.equals(type)) {
				budget = new TokenBudget(min, max);
			}
		}
		reader.endArray();
		ReasoningOptions result = new ReasoningOptions(levels, toggle, budget);
		return listed && result.isEmpty() ? null : result;
	}

	/** The next value if it is a string, <code>null</code> for any other value, which is skipped. */
	private static String stringOrSkip(JsonReader reader) throws IOException {
		if (reader.peek() == JsonToken.STRING) {
			return reader.nextString();
		}
		reader.skipValue();
		return null;
	}

	/** The strings of the next value if it is a list; everything else is skipped. */
	private static List<String> stringsOrSkip(JsonReader reader) throws IOException {
		if (reader.peek() != JsonToken.BEGIN_ARRAY) {
			reader.skipValue();
			return List.of();
		}
		List<String> result = new ArrayList<>();
		reader.beginArray();
		while (reader.hasNext()) {
			String value = stringOrSkip(reader);
			if (value != null) {
				result.add(value);
			}
		}
		reader.endArray();
		return result;
	}

	/**
	 * The next value if it is a number, limited to the range of <code>int</code>; <code>null</code> for
	 * any other value, which is skipped.
	 */
	private static Integer intOrSkip(JsonReader reader) throws IOException {
		if (reader.peek() == JsonToken.NUMBER) {
			return Integer.valueOf((int) reader.nextDouble());
		}
		reader.skipValue();
		return null;
	}

	private static ModelModalities parseModalities(JsonReader reader) throws IOException {
		List<String> input = List.of();
		List<String> output = List.of();

		reader.beginObject();
		while (reader.hasNext()) {
			String field = reader.nextName();
			switch (field) {
				case "input":
					input = parseStringArray(reader);
					break;
				case "output":
					output = parseStringArray(reader);
					break;
				default:
					reader.skipValue();
					break;
			}
		}
		reader.endObject();
		return new ModelModalities(input, output);
	}

	private static List<String> parseStringArray(JsonReader reader) throws IOException {
		List<String> items = new ArrayList<>();
		reader.beginArray();
		while (reader.hasNext()) {
			items.add(reader.nextString());
		}
		reader.endArray();
		return items;
	}
}
