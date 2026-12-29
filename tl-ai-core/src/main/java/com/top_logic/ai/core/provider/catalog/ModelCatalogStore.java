/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.basic.Logger;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.db.schema.properties.DBPropertiesSchema;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonToken;
import de.haumacher.msgbuf.json.JsonUtil;
import de.haumacher.msgbuf.json.JsonWriter;
import de.haumacher.msgbuf.server.io.ReaderAdapter;

/**
 * The updated model catalog of {@link LLMProviderService}, kept in the {@link DBProperties} of the
 * database.
 *
 * <p>
 * The catalog is stored provider by provider: the entry of each provider of the
 * <a href="https://models.dev">models.dev</a> catalog is one global property, its key
 * {@link #PROVIDER_KEY_PREFIX} followed by the ID of the provider, its value the JSON object the
 * catalog lists for the provider. The property {@link #META_KEY} says when the catalog was updated,
 * where it came from and which providers it lists. A reader reads only the providers it asks for.
 * </p>
 *
 * @see #store(Path, String, Instant, Map)
 * @see #read(Map)
 * @see #readProviders()
 * @see #clear()
 */
public final class ModelCatalogStore {

	/**
	 * Start of the key of the property holding the catalog entry of one provider; the ID of the
	 * provider follows.
	 */
	public static final String PROVIDER_KEY_PREFIX = "tl.ai.model-catalog.provider.";

	/**
	 * Key of the property describing the stored catalog: a JSON object with the fields
	 * {@link #META_UPDATED_AT}, {@link #META_URL} and {@link #META_PROVIDERS}.
	 */
	public static final String META_KEY = "tl.ai.model-catalog";

	/** Field of the {@link #META_KEY} object: when the catalog was downloaded, an ISO-8601 instant. */
	static final String META_UPDATED_AT = "updatedAt";

	/** Field of the {@link #META_KEY} object: the URL the catalog was downloaded from. */
	static final String META_URL = "url";

	/** Field of the {@link #META_KEY} object: the IDs of the providers stored, a list. */
	static final String META_PROVIDERS = "providers";

	private final ConnectionPool _pool;

	/**
	 * Creates a {@link ModelCatalogStore}.
	 *
	 * @param pool
	 *        The database whose {@link DBProperties} table holds the catalog.
	 */
	public ModelCatalogStore(ConnectionPool pool) {
		_pool = pool;
	}

	/**
	 * Reads the stored catalog.
	 *
	 * @param requestedModels
	 *        Map of catalog provider ID to the model IDs to extract. Only the properties of these
	 *        providers are read.
	 * @return The stored catalog, <code>null</code> if none is stored.
	 * @throws SQLException
	 *         If the database cannot be read.
	 * @throws IOException
	 *         If the stored catalog cannot be read.
	 */
	public StoredCatalog read(Map<String, Set<String>> requestedModels) throws SQLException, IOException {
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			String metaJson = DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY, META_KEY);
			if (metaJson == null) {
				return null;
			}
			Meta meta = Meta.parse(metaJson);
			List<String> keys = new ArrayList<>();
			for (String providerId : requestedModels.keySet()) {
				if (meta.providers().contains(providerId) && fitsKey(providerId)) {
					keys.add(providerKey(providerId));
				}
			}
			Map<String, String> entries = DBProperties.getProperties(connection, DBProperties.GLOBAL_PROPERTY,
				keys.toArray(new String[keys.size()]));
			Map<String, Map<String, ModelInfo>> models = new HashMap<>();
			for (Map.Entry<String, Set<String>> request : requestedModels.entrySet()) {
				String providerJson = entries.get(providerKey(request.getKey()));
				if (providerJson != null) {
					models.put(request.getKey(),
						ModelsDevFetcher.parseProvider(providerJson, request.getValue()));
				}
			}
			return new StoredCatalog(meta.updatedAt(), meta.url(), models);
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	/**
	 * Reads the providers of the stored catalog.
	 *
	 * <p>
	 * A provider entry that cannot be read is reported and left out.
	 * </p>
	 *
	 * @return The providers of the stored catalog, in the order of the catalog; <code>null</code>
	 *         if no catalog is stored.
	 * @throws SQLException
	 *         If the database cannot be read.
	 * @throws IOException
	 *         If the description of the stored catalog cannot be read.
	 */
	public List<CatalogProvider> readProviders() throws SQLException, IOException {
		PooledConnection connection = _pool.borrowReadConnection();
		try {
			String metaJson = DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY, META_KEY);
			if (metaJson == null) {
				return null;
			}
			Meta meta = Meta.parse(metaJson);
			List<String> keys = new ArrayList<>();
			for (String providerId : meta.providers()) {
				if (fitsKey(providerId)) {
					keys.add(providerKey(providerId));
				}
			}
			Map<String, String> entries = DBProperties.getProperties(connection, DBProperties.GLOBAL_PROPERTY,
				keys.toArray(new String[keys.size()]));
			List<CatalogProvider> result = new ArrayList<>();
			for (String providerId : meta.providers()) {
				String providerJson = entries.get(providerKey(providerId));
				if (providerJson == null) {
					continue;
				}
				try {
					result.add(ModelsDevFetcher.parseCatalogProvider(providerId, providerJson));
				} catch (IOException ex) {
					Logger.warn("The stored entry of the model catalog provider '" + providerId
						+ "' cannot be read: " + ex.getMessage(), ModelCatalogStore.class);
				}
			}
			return result;
		} finally {
			_pool.releaseReadConnection(connection);
		}
	}

	/**
	 * Replaces the stored catalog by the given downloaded one.
	 *
	 * <p>
	 * The file is read as a stream, one provider at a time. All properties are written in one
	 * transaction: the entry of every provider of the catalog, the description, and the removal of
	 * the providers no longer listed. Before the transaction commits, the entries of the requested
	 * providers are parsed: a catalog that cannot be read leaves the stored one untouched.
	 * </p>
	 *
	 * @param catalogFile
	 *        The downloaded models.dev catalog.
	 * @param url
	 *        Where the catalog was downloaded from.
	 * @param updatedAt
	 *        When it was downloaded.
	 * @param requestedModels
	 *        Map of catalog provider ID to the model IDs to extract for the result.
	 * @return The catalog now stored, with the requested models.
	 * @throws IOException
	 *         If the file is not a readable catalog. Nothing is changed.
	 * @throws SQLException
	 *         If the catalog cannot be written. Nothing is changed.
	 */
	public StoredCatalog store(Path catalogFile, String url, Instant updatedAt,
			Map<String, Set<String>> requestedModels) throws IOException, SQLException {
		PooledConnection connection = _pool.borrowWriteConnection();
		boolean committed = false;
		try {
			Set<String> previous = storedProviders(connection);
			Set<String> stored = new LinkedHashSet<>();
			Map<String, Map<String, ModelInfo>> models = new HashMap<>();
			try (InputStreamReader in = new InputStreamReader(Files.newInputStream(catalogFile), StandardCharsets.UTF_8)) {
				JsonReader reader = new JsonReader(new ReaderAdapter(in));
				reader.beginObject();
				while (reader.hasNext()) {
					String providerId = reader.nextName();
					if (reader.peek() != JsonToken.BEGIN_OBJECT) {
						throw new IOException("the entry of the provider '" + providerId + "' is no object");
					}
					String providerJson = copyValue(reader);
					if (!fitsKey(providerId)) {
						Logger.warn("The model catalog provider '" + providerId
							+ "' is not stored: its ID is too long for a property key.", ModelCatalogStore.class);
						continue;
					}
					Set<String> wanted = requestedModels.get(providerId);
					if (wanted != null) {
						models.put(providerId, ModelsDevFetcher.parseProvider(providerJson, wanted));
					}
					DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, providerKey(providerId),
						providerJson);
					stored.add(providerId);
				}
				reader.endObject();
				if (reader.peek() != JsonToken.END_DOCUMENT) {
					throw new IOException("text after the catalog");
				}
			} catch (RuntimeException ex) {
				throw new IOException(ex.getMessage(), ex);
			}
			for (String providerId : previous) {
				if (!stored.contains(providerId)) {
					DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, providerKey(providerId), null);
				}
			}
			Meta meta = new Meta(updatedAt, url, List.copyOf(stored));
			DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, META_KEY, meta.toJson());
			connection.commit();
			committed = true;
			return new StoredCatalog(updatedAt, url, models);
		} finally {
			try {
				if (!committed) {
					connection.rollback();
				}
			} finally {
				_pool.releaseWriteConnection(connection);
			}
		}
	}

	/**
	 * Removes the stored catalog.
	 *
	 * @return Whether a catalog was stored.
	 * @throws SQLException
	 *         If the catalog cannot be removed. Nothing is changed.
	 */
	public boolean clear() throws SQLException {
		PooledConnection connection = _pool.borrowWriteConnection();
		boolean committed = false;
		try {
			String metaJson = DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY, META_KEY);
			if (metaJson == null) {
				return false;
			}
			for (String providerId : storedProviders(connection)) {
				DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, providerKey(providerId), null);
			}
			DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, META_KEY, null);
			connection.commit();
			committed = true;
			return true;
		} finally {
			try {
				if (!committed) {
					connection.rollback();
				}
			} finally {
				_pool.releaseWriteConnection(connection);
			}
		}
	}

	/**
	 * The IDs of the providers whose entries are stored; empty if no catalog is stored.
	 *
	 * <p>
	 * A description that cannot be read names no provider: the entries it describes are then left
	 * in the table, where nobody reads them.
	 * </p>
	 */
	private static Set<String> storedProviders(PooledConnection connection) throws SQLException {
		String metaJson = DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY, META_KEY);
		if (metaJson == null) {
			return Set.of();
		}
		try {
			return new LinkedHashSet<>(Meta.parse(metaJson).providers());
		} catch (IOException ex) {
			Logger.warn("The description of the stored model catalog cannot be read: " + ex.getMessage(),
				ModelCatalogStore.class);
			return Set.of();
		}
	}

	/**
	 * The JSON text of the next value of the given reader.
	 */
	private static String copyValue(JsonReader reader) throws IOException {
		Object value = JsonUtil.nextJsonValue(reader);
		StringW buffer = new StringW();
		try (JsonWriter writer = new JsonWriter(buffer)) {
			JsonUtil.writeJsonValue(writer, value);
		}
		return buffer.toString();
	}

	/**
	 * The key of the property holding the entry of the given provider.
	 */
	static String providerKey(String providerId) {
		return PROVIDER_KEY_PREFIX + providerId;
	}

	private static boolean fitsKey(String providerId) {
		return providerKey(providerId).length() <= DBPropertiesSchema.PROP_KEY_COLUMN_SIZE;
	}

	/**
	 * A catalog read from or written to the store.
	 *
	 * @param updatedAt
	 *        When the catalog was downloaded.
	 * @param url
	 *        Where it was downloaded from.
	 * @param models
	 *        The requested models it lists, by catalog provider ID and model ID.
	 */
	public record StoredCatalog(Instant updatedAt, String url, Map<String, Map<String, ModelInfo>> models) {

		/**
		 * Creates a {@link StoredCatalog}.
		 */
		public StoredCatalog {
			models = Map.copyOf(models);
		}
	}

	/**
	 * The content of the property {@link ModelCatalogStore#META_KEY}.
	 */
	private record Meta(Instant updatedAt, String url, List<String> providers) {

		static Meta parse(String json) throws IOException {
			Instant updatedAt = null;
			String url = null;
			List<String> providers = new ArrayList<>();
			try {
				JsonReader reader = new JsonReader(new StringR(json));
				reader.beginObject();
				while (reader.hasNext()) {
					switch (reader.nextName()) {
						case META_UPDATED_AT:
							updatedAt = Instant.parse(reader.nextString());
							break;
						case META_URL:
							url = reader.nextString();
							break;
						case META_PROVIDERS:
							reader.beginArray();
							while (reader.hasNext()) {
								providers.add(reader.nextString());
							}
							reader.endArray();
							break;
						default:
							reader.skipValue();
							break;
					}
				}
				reader.endObject();
			} catch (RuntimeException ex) {
				throw new IOException(ex.getMessage(), ex);
			}
			if (updatedAt == null) {
				throw new IOException("no field " + META_UPDATED_AT);
			}
			return new Meta(updatedAt, url, providers);
		}

		String toJson() throws IOException {
			StringW buffer = new StringW();
			try (JsonWriter writer = new JsonWriter(buffer)) {
				writer.beginObject();
				writer.name(META_UPDATED_AT).value(updatedAt.toString());
				writer.name(META_URL).value(url);
				writer.name(META_PROVIDERS).beginArray();
				for (String provider : providers) {
					writer.value(provider);
				}
				writer.endArray();
				writer.endObject();
			}
			return buffer.toString();
		}
	}

}
