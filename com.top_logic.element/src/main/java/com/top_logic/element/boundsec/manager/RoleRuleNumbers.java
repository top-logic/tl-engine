/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.manager;

import java.sql.SQLException;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.UnaryOperator;

import com.top_logic.basic.Logger;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.knowledge.security.SecurityStorage;

/**
 * The persistent numbers of the role rules under which their entries stand in the
 * {@link SecurityStorage}, together with the definitions the stored entries were computed from.
 *
 * <p>
 * The state is kept in the global {@link DBProperties} property {@link #PROPERTY}, so that all
 * cluster nodes share it. It consists of a content version and an entry for each rule identifier:
 * the number of the rule and the hash of the definition from which the entries of the rule in the
 * security storage were computed. Changes are written with
 * {@link DBProperties#compareAndSet(PooledConnection, String, String, String, String)}, a node
 * whose view of the state is outdated reads it again and repeats its change.
 * </p>
 *
 * <p>
 * Each change of the entries of the rules in the security storage increments the
 * {@link #getGeneration() generation}, which is kept in the small property
 * {@link #GENERATION_PROPERTY}, so that a commit can check cheaply whether the rules it evaluates
 * are the rules the storage was computed with.
 * </p>
 *
 * <p>
 * Instances are immutable, each change creates a new instance.
 * </p>
 */
final class RoleRuleNumbers {

	/**
	 * Name of the global {@link DBProperties} property holding the state.
	 */
	static final String PROPERTY = "roleRules.numbers";

	/**
	 * Name of the global {@link DBProperties} property holding the {@link #getGeneration()
	 * generation}.
	 */
	static final String GENERATION_PROPERTY = "roleRules.generation";

	/**
	 * Generation of a database without stored state.
	 */
	static final long NO_GENERATION = 0;

	/**
	 * Global {@link DBProperties} properties in which an engine before the introduction of
	 * {@link #PROPERTY} recorded the definitions of the rules the security storage was built with.
	 *
	 * <p>
	 * They are deleted in the transaction that stores the state for the first time.
	 * </p>
	 */
	static final List<String> OBSOLETE_PROPERTIES = List.of("roleRules.version", "security-parents.version");

	/**
	 * Version of the content of the security storage that is consistent with the stored numbers and
	 * definition hashes.
	 *
	 * <p>
	 * The version is stored after the security storage was rebuilt completely. A stored state with
	 * another version requires a complete rebuild of the storage: this is the case before the first
	 * rebuild, if a rebuild was interrupted, and when this value is changed. It is changed whenever
	 * a change of the engine lets unchanged rules produce other entries in a security storage.
	 * </p>
	 */
	static final String CONTENT_VERSION = "3";

	/**
	 * Content version of a state that is not consistent with the security storage.
	 */
	static final String NO_CONTENT_VERSION = "-";

	/**
	 * Largest number of a rule, limited by the column {@link SecurityStorage#ATTRIBUTE_REASON}.
	 */
	static final int MAX_NUMBER = Short.MAX_VALUE;

	/**
	 * Number of attempts to write a change before giving up.
	 */
	private static final int MAX_ATTEMPTS = 10;

	private static final String NO_HASH = "-";

	private static final char SEPARATOR = '\t';

	private static final char LINE_END = '\n';

	/**
	 * The state of a database without stored state.
	 */
	static final RoleRuleNumbers NONE =
		new RoleRuleNumbers(null, NO_GENERATION, NO_CONTENT_VERSION, Collections.emptyMap(), NO_GENERATION);

	/**
	 * Entry of a rule.
	 *
	 * @param number
	 *        The number under which the entries of the rule stand in the security storage.
	 * @param hash
	 *        Hash of the definition the entries of the rule were computed from, <code>null</code>
	 *        if no entries are known to be computed for the rule.
	 */
	record Entry(int number, String hash) {
		// Pure value.
	}

	private final String _serialized;

	private final long _storedGeneration;

	private final String _contentVersion;

	private final Map<String, Entry> _entries;

	private final long _generation;

	private RoleRuleNumbers(String serialized, long storedGeneration, String contentVersion,
			Map<String, Entry> entries, long generation) {
		_serialized = serialized;
		_storedGeneration = storedGeneration;
		_contentVersion = contentVersion;
		_entries = entries;
		_generation = generation;
	}

	private RoleRuleNumbers derive(String contentVersion, Map<String, Entry> entries, long generation) {
		return new RoleRuleNumbers(_serialized, _storedGeneration, contentVersion, entries, generation);
	}

	/**
	 * The generation of the entries of the rules in the security storage.
	 *
	 * <p>
	 * The generation increases with each change of the entries of the rules, see
	 * {@link #nextGeneration()}.
	 * </p>
	 */
	long getGeneration() {
		return _generation;
	}

	/**
	 * This state with the next {@link #getGeneration() generation}.
	 */
	RoleRuleNumbers nextGeneration() {
		return derive(_contentVersion, _entries, _generation + 1);
	}

	/**
	 * The content version of the security storage this state is consistent with.
	 *
	 * @see #CONTENT_VERSION
	 * @see #NO_CONTENT_VERSION
	 */
	String getContentVersion() {
		return _contentVersion;
	}

	/**
	 * Whether this state was read from the database, i.e. the numbers were stored before.
	 */
	boolean hasState() {
		return _serialized != null;
	}

	/**
	 * Whether the security storage holds entries consistent with this state.
	 */
	boolean isStorageConsistent() {
		return CONTENT_VERSION.equals(_contentVersion);
	}

	/**
	 * The entries by rule identifier.
	 */
	Map<String, Entry> getEntries() {
		return _entries;
	}

	/**
	 * The entry of the rule with the given identifier, <code>null</code> if the rule has no number.
	 */
	Entry getEntry(String ruleId) {
		return _entries.get(ruleId);
	}

	/**
	 * A state in which each of the given rules has a number.
	 *
	 * <p>
	 * A rule without number receives the smallest number that no rule of this state has. A number
	 * is free again only after the rule that had it was removed with
	 * {@link #withChanges(Map, Collection)}, i.e. after its entries were deleted from the security
	 * storage.
	 * </p>
	 *
	 * @return This instance, if all rules already have a number.
	 * @throws IllegalStateException
	 *         If no number up to {@link #MAX_NUMBER} is free for a rule.
	 */
	RoleRuleNumbers withNumbers(Collection<String> ruleIds) {
		Map<String, Entry> entries = null;
		BitSet used = null;
		for (String ruleId : ruleIds) {
			if (_entries.containsKey(ruleId)) {
				continue;
			}
			if (entries == null) {
				entries = new HashMap<>(_entries);
				used = new BitSet();
				for (Entry entry : _entries.values()) {
					used.set(entry.number());
				}
			}
			int number = used.nextClearBit(0);
			if (number > MAX_NUMBER) {
				throw new IllegalStateException("No number left for role rule '" + ruleId + "': All "
					+ (MAX_NUMBER + 1) + " numbers of the security storage are taken by role rules and by removed"
					+ " role rules whose entries are not yet deleted. Reduce the number of role rules.");
			}
			used.set(number);
			entries.put(ruleId, new Entry(number, null));
		}
		if (entries == null) {
			return this;
		}
		return derive(_contentVersion, entries, _generation);
	}

	/**
	 * A state with the given changes.
	 *
	 * @param hashes
	 *        New definition hashes by rule identifier. A rule must have a number.
	 * @param removed
	 *        Identifiers of rules whose entries are removed.
	 */
	RoleRuleNumbers withChanges(Map<String, String> hashes, Collection<String> removed) {
		Map<String, Entry> entries = new HashMap<>(_entries);
		for (Map.Entry<String, String> change : hashes.entrySet()) {
			Entry entry = entries.get(change.getKey());
			if (entry == null) {
				throw new IllegalArgumentException("Rule without number: " + change.getKey());
			}
			entries.put(change.getKey(), new Entry(entry.number(), change.getValue()));
		}
		entries.keySet().removeAll(removed);
		return derive(_contentVersion, entries, _generation);
	}

	/**
	 * The state after a complete rebuild of the security storage.
	 *
	 * @param hashes
	 *        The definition hashes of the rules the storage was rebuilt with, by rule identifier.
	 *        All other rules have no entries after the rebuild.
	 */
	RoleRuleNumbers afterRebuild(Map<String, String> hashes) {
		Map<String, Entry> entries = new HashMap<>();
		for (Map.Entry<String, Entry> stored : _entries.entrySet()) {
			Entry entry = stored.getValue();
			entries.put(stored.getKey(), new Entry(entry.number(), hashes.get(stored.getKey())));
		}
		return derive(CONTENT_VERSION, entries, _generation);
	}

	/**
	 * The state with an empty content version, that requires a complete rebuild of the security
	 * storage.
	 */
	RoleRuleNumbers inconsistent() {
		return derive(NO_CONTENT_VERSION, _entries, _generation);
	}

	/**
	 * Reads the state in the given transaction.
	 */
	static RoleRuleNumbers read(PooledConnection connection) throws SQLException {
		long generation = readGeneration(connection);
		String value = DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY, PROPERTY);
		if (value == null) {
			return new RoleRuleNumbers(null, generation, NO_CONTENT_VERSION, Collections.emptyMap(), generation);
		}
		return parse(value, generation);
	}

	/**
	 * Reads only the stored {@link #getGeneration() generation} in the given transaction.
	 */
	static long readGeneration(PooledConnection connection) throws SQLException {
		String value = DBProperties.getProperty(connection, DBProperties.GLOBAL_PROPERTY, GENERATION_PROPERTY);
		if (value == null) {
			return NO_GENERATION;
		}
		try {
			return Long.parseLong(value);
		} catch (NumberFormatException ex) {
			Logger.error("Invalid generation of the role rules: " + value, RoleRuleNumbers.class);
			return NO_GENERATION;
		}
	}

	/**
	 * Reads the stored state.
	 */
	static RoleRuleNumbers read(ConnectionPool pool) {
		PooledConnection connection = pool.borrowReadConnection();
		try {
			return read(connection);
		} catch (SQLException ex) {
			throw new IllegalStateException("Unable to read the numbers of the role rules.", ex);
		} finally {
			pool.releaseReadConnection(connection);
		}
	}

	/**
	 * Writes this state in the given transaction, if the stored state is still the one this state
	 * was derived from.
	 *
	 * <p>
	 * When no state is stored yet, the {@link #OBSOLETE_PROPERTIES} are deleted in the same
	 * transaction.
	 * </p>
	 *
	 * @return Whether the state was written. <code>false</code>, if the stored state was changed
	 *         concurrently.
	 */
	boolean store(PooledConnection connection) throws SQLException {
		String value = serialize();
		if (!value.equals(_serialized)) {
			boolean stored =
				DBProperties.compareAndSet(connection, DBProperties.GLOBAL_PROPERTY, PROPERTY, _serialized, value);
			if (!stored) {
				return false;
			}
			if (_serialized == null) {
				for (String obsolete : OBSOLETE_PROPERTIES) {
					DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, obsolete, null);
				}
			}
		}
		if (_generation != _storedGeneration) {
			if (value.equals(_serialized) && readGeneration(connection) != _storedGeneration) {
				// The generation was changed concurrently without a change of the numbers.
				return false;
			}
			DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY, GENERATION_PROPERTY,
				Long.toString(_generation));
		}
		return true;
	}

	/**
	 * Reads the stored state, applies the given change and stores the result, each in an own
	 * transaction, until no other node changed the state in between.
	 *
	 * @param pool
	 *        The pool to borrow the connection from.
	 * @param change
	 *        Computes the new state from the stored one.
	 * @return The stored state.
	 */
	static RoleRuleNumbers update(ConnectionPool pool, UnaryOperator<RoleRuleNumbers> change) {
		SQLException problem = null;
		for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
			PooledConnection connection = pool.borrowWriteConnection();
			try {
				RoleRuleNumbers stored = read(connection);
				RoleRuleNumbers changed = change.apply(stored);
				if (changed.store(connection)) {
					connection.commit();
					return changed.stored();
				}
				connection.rollback();
			} catch (SQLException ex) {
				problem = ex;
				rollback(connection);
			} finally {
				pool.releaseWriteConnection(connection);
			}
		}
		throw new IllegalStateException("Unable to store the numbers of the role rules.", problem);
	}

	private static void rollback(PooledConnection connection) {
		try {
			connection.rollback();
		} catch (SQLException ex) {
			Logger.error("Unable to roll back.", ex, RoleRuleNumbers.class);
		}
	}

	/**
	 * This state as it is read after it is {@link #store(PooledConnection) stored}.
	 */
	RoleRuleNumbers stored() {
		String value = serialize();
		if (value.equals(_serialized) && _generation == _storedGeneration) {
			return this;
		}
		return new RoleRuleNumbers(value, _generation, _contentVersion, _entries, _generation);
	}

	private String serialize() {
		StringBuilder result = new StringBuilder();
		result.append(_contentVersion).append(LINE_END);
		Map<Integer, Map.Entry<String, Entry>> byNumber = new TreeMap<>();
		for (Map.Entry<String, Entry> entry : _entries.entrySet()) {
			byNumber.put(entry.getValue().number(), entry);
		}
		for (Map.Entry<String, Entry> entry : byNumber.values()) {
			Entry value = entry.getValue();
			result.append(value.number()).append(SEPARATOR);
			result.append(value.hash() == null ? NO_HASH : value.hash()).append(SEPARATOR);
			appendEscaped(result, entry.getKey());
			result.append(LINE_END);
		}
		return result.toString();
	}

	private static RoleRuleNumbers parse(String value, long generation) {
		String[] lines = value.split(String.valueOf(LINE_END));
		Map<String, Entry> entries = new HashMap<>();
		for (int n = 1; n < lines.length; n++) {
			String line = lines[n];
			if (line.isEmpty()) {
				continue;
			}
			int hashStart = line.indexOf(SEPARATOR);
			int idStart = hashStart < 0 ? -1 : line.indexOf(SEPARATOR, hashStart + 1);
			if (idStart < 0) {
				Logger.error("Invalid entry in the numbers of the role rules, rebuilding the security storage: "
					+ line, RoleRuleNumbers.class);
				return new RoleRuleNumbers(value, generation, NO_CONTENT_VERSION, Collections.emptyMap(), generation);
			}
			int number = Integer.parseInt(line.substring(0, hashStart));
			String hash = line.substring(hashStart + 1, idStart);
			String ruleId = unescape(line.substring(idStart + 1));
			entries.put(ruleId, new Entry(number, NO_HASH.equals(hash) ? null : hash));
		}
		return new RoleRuleNumbers(value, generation, lines.length == 0 ? NO_CONTENT_VERSION : lines[0], entries,
			generation);
	}

	private static void appendEscaped(StringBuilder out, String text) {
		for (int n = 0, length = text.length(); n < length; n++) {
			char ch = text.charAt(n);
			switch (ch) {
				case '\\':
					out.append("\\\\");
					break;
				case '\n':
					out.append("\\n");
					break;
				case '\r':
					out.append("\\r");
					break;
				default:
					out.append(ch);
			}
		}
	}

	private static String unescape(String text) {
		if (text.indexOf('\\') < 0) {
			return text;
		}
		StringBuilder result = new StringBuilder(text.length());
		for (int n = 0, length = text.length(); n < length; n++) {
			char ch = text.charAt(n);
			if (ch == '\\' && n + 1 < length) {
				char next = text.charAt(++n);
				result.append(next == 'n' ? '\n' : next == 'r' ? '\r' : next);
			} else {
				result.append(ch);
			}
		}
		return result.toString();
	}

}
