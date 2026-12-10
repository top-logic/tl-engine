/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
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
import java.util.concurrent.atomic.AtomicBoolean;

import com.top_logic.basic.Logger;
import com.top_logic.basic.credential.HttpClients;
import com.top_logic.ai.core.provider.catalog.ModelInfo.InterleavedConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelCapabilities;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelCost;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelDates;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelLimits;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ModelModalities;
import com.top_logic.ai.core.provider.catalog.ModelInfo.TieredCost;

import de.haumacher.msgbuf.io.Reader;
import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonToken;
import de.haumacher.msgbuf.server.io.ReaderAdapter;

/**
 * Fetches and parses model metadata from the models.dev catalog API.
 *
 * <p>
 * Given a map of catalog provider IDs to requested model IDs, this class fetches
 * the JSON catalog - or reads the bundled snapshot of it - and extracts only the requested entries
 * into {@link ModelInfo} records.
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
 * reading, so the catalog as a whole is never held in memory. Only {@link #readAll(InputStream,
 * ResolvedModel.Origin)} builds every entry, for a display of the whole catalog.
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

	private ModelsDevFetcher() {
		// Utility class.
	}

	/**
	 * Fetches model metadata from the given catalog URL.
	 *
	 * <p>
	 * The whole exchange - name resolution, connect, headers and body - must complete within the
	 * given deadline. The JDK's request timeout ends when the headers arrive, so a server that
	 * answers at once and then sends its body slowly would otherwise hold the caller for as long as
	 * it likes. When the deadline passes, the request is cancelled or, once the headers have
	 * arrived, the body stream is closed.
	 * </p>
	 *
	 * <p>
	 * The body is parsed while it arrives; the catalog as a whole is never held in memory.
	 * </p>
	 *
	 * @param catalogUrl
	 *        The URL to fetch (e.g. "https://models.dev/api.json").
	 * @param requestedModels
	 *        Map of catalog provider ID to the set of model IDs to extract.
	 * @param deadline
	 *        The time the whole fetch may take.
	 * @return Map of model ID to parsed {@link ModelInfo}, for all successfully resolved models.
	 * @throws IOException
	 *         If the catalog could not be fetched within the deadline; the message says why.
	 * @throws InterruptedException
	 *         If the calling thread was interrupted while waiting; the request is cancelled.
	 */
	public static Map<String, ModelInfo> fetch(String catalogUrl, Map<String, Set<String>> requestedModels,
			Duration deadline) throws IOException, InterruptedException {
		return fetch(catalogUrl, requestedModels, deadline, null);
	}

	/**
	 * Fetches model metadata from the given catalog URL and hands the answer on as it was received.
	 *
	 * @param bodyCopy
	 *        Receives the bytes of the catalog while they are read, so that the caller can read the
	 *        whole catalog later with {@link #readAll(InputStream, ResolvedModel.Origin)} without
	 *        another request. Not closed. <code>null</code> to keep no copy.
	 *
	 * @see #fetch(String, Map, Duration)
	 */
	public static Map<String, ModelInfo> fetch(String catalogUrl, Map<String, Set<String>> requestedModels,
			Duration deadline, OutputStream bodyCopy) throws IOException, InterruptedException {
		long end = System.nanoTime() + deadline.toNanos();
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
		// Ended with the fetch: the client is of no use to a later one.
		HttpClient client = HttpClient.newBuilder().connectTimeout(deadline).build();
		try {
			CompletableFuture<HttpResponse<InputStream>> exchange =
				client.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
			HttpResponse<InputStream> response;
			try {
				response = exchange.get(deadline.toMillis(), TimeUnit.MILLISECONDS);
			} catch (TimeoutException ex) {
				throw new IOException(noAnswerWithin(deadline), ex);
			} catch (ExecutionException ex) {
				Throwable cause = ex.getCause();
				throw new IOException(cause.getMessage() != null ? cause.getMessage() : cause.toString(), cause);
			} finally {
				// Aborts the exchange when its headers did not arrive.
				exchange.cancel(true);
			}
			try (InputStream body = response.body()) {
				if (response.statusCode() != 200) {
					throw new IOException("HTTP " + response.statusCode());
				}
				return readBody(body, bodyCopy, requestedModels, deadline, end - System.nanoTime());
			}
		} finally {
			// Not a plain close: that waits without bound for an exchange that ran into the
			// deadline.
			HttpClients.close(client);
		}
	}

	/**
	 * Parses the body of a catalog answer, closing it when the deadline passes.
	 *
	 * @param bodyCopy
	 *        Receives the bytes of the body, or <code>null</code>.
	 * @param remainingNanos
	 *        The time left until the deadline of the whole fetch.
	 */
	private static Map<String, ModelInfo> readBody(InputStream body, OutputStream bodyCopy,
			Map<String, Set<String>> requestedModels, Duration deadline, long remainingNanos)
			throws IOException, InterruptedException {
		AtomicBoolean expired = new AtomicBoolean();
		CompletableFuture<Void> closer = CompletableFuture.runAsync(() -> {
			expired.set(true);
			try {
				// Ends a read that waits for the next part of the body.
				body.close();
			} catch (IOException ex) {
				Logger.info("Closing the catalog stream at its deadline failed: " + ex.getMessage(),
					ModelsDevFetcher.class);
			}
		}, CompletableFuture.delayedExecutor(Math.max(0, remainingNanos), TimeUnit.NANOSECONDS));
		Map<String, ModelInfo> result = new HashMap<>();
		try {
			InputStream in = bodyCopy == null ? body : new CopiedInput(body, bodyCopy);
			parse(new ReaderAdapter(new InputStreamReader(in, StandardCharsets.UTF_8)), requestedModels, result);
			if (bodyCopy != null) {
				// The parser stops at the end of the catalog object: what follows completes the copy.
				in.transferTo(OutputStream.nullOutputStream());
			}
			return result;
		} catch (IOException | RuntimeException ex) {
			if (expired.get()) {
				throw new IOException(noAnswerWithin(deadline), ex);
			}
			if (Thread.interrupted()) {
				InterruptedException interrupted = new InterruptedException("catalog read interrupted");
				interrupted.initCause(ex);
				throw interrupted;
			}
			// Not swallowed as in parseJson(): an unreadable answer - a proxy's login page served
			// with 200 - must not replace a catalog that is known to be good.
			throw new IOException("unreadable catalog: " + ex.getMessage(), ex);
		} finally {
			closer.cancel(false);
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
	 * @return Map of model ID to parsed {@link ModelInfo}, for all models the snapshot knows.
	 */
	public static Map<String, ModelInfo> loadSnapshot(Map<String, Set<String>> requestedModels) {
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
	 * Loads every model of the bundled snapshot resource.
	 *
	 * <p>
	 * A snapshot that cannot be read is reported as error and results in an empty list, as in
	 * {@link #loadSnapshot(Map)}.
	 * </p>
	 *
	 * @return The models of all providers of the snapshot, in its order, with the origin
	 *         {@link ResolvedModel.Origin#BUNDLED}.
	 */
	public static List<CatalogModel> loadWholeSnapshot() {
		try (InputStream in = ModelsDevFetcher.class.getResourceAsStream(SNAPSHOT_RESOURCE)) {
			if (in == null) {
				Logger.error("Bundled models.dev snapshot not found on classpath.", ModelsDevFetcher.class);
				return List.of();
			}
			return readAll(in, ResolvedModel.Origin.BUNDLED);
		} catch (IOException | RuntimeException ex) {
			Logger.error("Failed to read the bundled models.dev snapshot: " + ex.getMessage(), ex,
				ModelsDevFetcher.class);
			return List.of();
		}
	}

	/**
	 * Reads every model of the given catalog.
	 *
	 * <p>
	 * An entry without ID or without context window is left out, as it is for a requested model.
	 * </p>
	 *
	 * @param in
	 *        The UTF-8 encoded models.dev JSON catalog. The stream is not closed.
	 * @param origin
	 *        The catalog the stream comes from, the origin of the entries read.
	 * @return The models of all providers, in the order of the catalog.
	 * @throws IOException
	 *         If the stream cannot be read.
	 * @throws RuntimeException
	 *         If the stream is no catalog.
	 */
	public static List<CatalogModel> readAll(InputStream in, ResolvedModel.Origin origin) throws IOException {
		List<CatalogModel> result = new ArrayList<>();
		JsonReader reader = new JsonReader(new ReaderAdapter(new InputStreamReader(in, StandardCharsets.UTF_8)));
		reader.beginObject();
		while (reader.hasNext()) {
			String providerId = reader.nextName();
			reader.beginObject();
			while (reader.hasNext()) {
				if ("models".equals(reader.nextName())) {
					reader.beginObject();
					while (reader.hasNext()) {
						String modelKey = reader.nextName();
						ModelInfo info = parseModelEntry(reader);
						if (info != null) {
							result.add(new CatalogModel(providerId, modelKey, new ResolvedModel(info, origin)));
						}
					}
					reader.endObject();
				} else {
					reader.skipValue();
				}
			}
			reader.endObject();
		}
		reader.endObject();
		return result;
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
	 * @return Map of model ID to parsed {@link ModelInfo}, or an empty map if the catalog could not
	 *         be read.
	 */
	static Map<String, ModelInfo> loadSnapshot(InputStream in, Map<String, Set<String>> requestedModels) {
		Map<String, ModelInfo> result = new HashMap<>();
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
	 * @return Map of model ID to parsed {@link ModelInfo}.
	 */
	public static Map<String, ModelInfo> parseJson(String json, Map<String, Set<String>> requestedModels) {
		Map<String, ModelInfo> result = new HashMap<>();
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
	private static void parse(Reader in, Map<String, Set<String>> requestedModels, Map<String, ModelInfo> result)
			throws IOException {
		JsonReader reader = new JsonReader(in);
		reader.beginObject();
		while (reader.hasNext()) {
			String providerId = reader.nextName();
			Set<String> wantedModels = requestedModels.get(providerId);
			if (wantedModels == null) {
				reader.skipValue();
				continue;
			}
			parseProvider(reader, wantedModels, result);
		}
		reader.endObject();
	}

	private static void parseProvider(JsonReader reader, Set<String> wantedModels, Map<String, ModelInfo> result)
			throws IOException {
		reader.beginObject();
		while (reader.hasNext()) {
			String field = reader.nextName();
			if ("models".equals(field)) {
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
				case "id":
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
				interleaved),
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

	/**
	 * A stream handing every byte read from it on to a copy.
	 */
	private static final class CopiedInput extends FilterInputStream {

		private final OutputStream _copy;

		CopiedInput(InputStream in, OutputStream copy) {
			super(in);
			_copy = copy;
		}

		@Override
		public int read() throws IOException {
			int result = super.read();
			if (result >= 0) {
				_copy.write(result);
			}
			return result;
		}

		@Override
		public int read(byte[] buffer, int offset, int length) throws IOException {
			int count = super.read(buffer, offset, length);
			if (count > 0) {
				_copy.write(buffer, offset, count);
			}
			return count;
		}

		@Override
		public boolean markSupported() {
			return false;
		}
	}
}
