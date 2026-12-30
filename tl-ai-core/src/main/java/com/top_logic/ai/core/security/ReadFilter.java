/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.Set;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.layout.provider.FormerLabel;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.wysiwyg.ui.StructuredText;
import com.top_logic.layout.wysiwyg.ui.TLObjectLinkUtil;
import com.top_logic.layout.wysiwyg.ui.i18n.I18NStructuredText;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.citation.CitationKinds;
import com.top_logic.ai.core.citation.ReadingListBinding;
import com.top_logic.ai.tool.api.ReadSource;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.tool.api.UntrustedEnvelope;

import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonUtil;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * The one place a {@link TLObject} becomes something a language model gets to see.
 *
 * <p>
 * Every conversion of model data into a tool result goes through an instance of this class, and an
 * instance cannot exist without the {@link ModelSecurity} of the run whose principal is being served.
 * That is the whole design: the leaks this closes - {@code getInstance} serialising every attribute of
 * any object addressable by TID, {@code listInstances} reporting unfiltered identities and counts, a
 * TL-Script result rendering {@code _tid}/{@code _type}/{@code _display} for every object it returned -
 * were three tools each having written their own serialiser and each having forgotten. So there is one
 * serialiser, it takes the principal's rights as a constructor argument, and the helpers that used to
 * make forgetting easy no longer exist.
 * </p>
 *
 * <h2>What it enforces</h2>
 *
 * <p>
 * The rules are those of the {@link ModelSecurity#canDiscover(TLObject) Discover} right, as TL-Script
 * and the user interface apply them:
 * </p>
 *
 * <ul>
 * <li>An object the principal may discover is disclosed with its identity - {@link #TID},
 * {@link #TYPE} and {@link #DISPLAY} - also when the principal may not read it. A transient object
 * has no identifier: it is marked with {@link #TRANSIENT} instead of {@link #TID}.</li>
 * <li>An object the principal may not discover contributes <b>nothing</b>: no identifier, no type, no
 * label, no attribute value. In a collection, and as the value of an attribute or of a map entry, it
 * is replaced by the placeholder <code>{"_hidden": true}</code> (key {@link #HIDDEN}), so that the
 * number and the order of the elements of a reference are kept. The placeholder is the same for every
 * hidden object and says nothing about it. A collection that holds a placeholder becomes a list, so
 * that two hidden elements of a set stay two. A map entry <em>keyed</em> by such an object is left out,
 * since several placeholder keys would collide. {@link #visible(Object)} returns <code>null</code>
 * for such an object at the top level, so that a caller that expects an object gets none;
 * {@link #disclose(Object)} returns the placeholder. This is the masked view of a value, which the
 * tools that read the attribute values of an object show.</li>
 * <li>The result of a script is shown in the filtered view instead, the one the secured evaluation of
 * TL-Script delivers: {@link #filtered(Object)} removes an object the principal may not discover,
 * without a placeholder.</li>
 * <li>{@link #attributesOf(TLObject)} respects <b>per-attribute</b> Read: an attribute the principal
 * may not read is left out, and the readable ones are reported also for an object the principal may
 * discover but not read.</li>
 * <li>A link to an object in a formatted text is masked if the principal may not discover the
 * object.</li>
 * <li>Filtering is <b>recursive</b>: through collections, through map keys and values, through arrays
 * and through object-valued attributes, not only at the top level. Like the engine's
 * {@link SearchExpression#filterSecurity(Object)}, the input is returned unchanged when nothing had
 * to be replaced.</li>
 * </ul>
 *
 * <h2>What it says about what it discloses</h2>
 *
 * <p>
 * Read rights decide which business data reaches the model; they do not say what that data <em>is</em>.
 * It is text other end users wrote, so every rendering leaving this class is
 * {@link #marked(String, String) marked} with the same untrusted-content envelope a fetched web page
 * gets. The marking is additional to the filtering and replaces none of it.
 * </p>
 *
 * <h2>What it does not claim</h2>
 *
 * <p>
 * <b>Aggregates are not filtered here.</b> A count, a sum or a maximum computed <em>inside</em>
 * TL-Script (<code>all(`x`).size()</code>) is a number by the time it arrives here, and no read filter
 * can tell which objects it counted. What keeps such a number from disclosing a cardinality is the
 * secured evaluation of the script: {@code all()}, references and the inputs deliver only the objects
 * the acting account may discover, so the aggregate counts those and no other. Per-object read
 * filtering covers identity, labels and attribute values of the objects that reach the result.
 * </p>
 *
 * @see ModelSecurity
 * @see com.top_logic.ai.core.tools.model.TidResolver
 */
public final class ReadFilter {

	/** The key an object's identifier is disclosed under. */
	public static final String TID = "_tid";

	/**
	 * The key that marks a transient object, in place of {@link #TID}: it exists only in the
	 * evaluation that created it and has no identifier a later tool call could resolve.
	 */
	public static final String TRANSIENT = "_transient";

	/** The key an object's qualified type name is disclosed under. */
	public static final String TYPE = "_type";

	/** The key an object's display label is disclosed under. */
	public static final String DISPLAY = "_display";

	/**
	 * The key of the placeholder an object is disclosed as that the principal may not discover: the
	 * placeholder is <code>{"_hidden": true}</code>, see {@link #disclose(Object)}.
	 */
	public static final String HIDDEN = "_hidden";

	/** The key the shown entries of a cut list are disclosed under, see {@link #disclose(Object, int)}. */
	public static final String ITEMS = "items";

	/** The key the size of a cut list is disclosed under, see {@link #disclose(Object, int)}. */
	public static final String TOTAL = "total";

	/** How a point in time is written that is not a day: with seconds and the zone's offset. */
	private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssXXX");

	/**
	 * The placeholder of an object the principal may not discover, in the structure-preserving form of
	 * {@link #visible(Object)}; disclosed as <code>{"_hidden": true}</code>.
	 */
	private static final Map<String, Object> PLACEHOLDER = Map.of(HIDDEN, Boolean.TRUE);

	private final ModelSecurity _security;

	private ReadFilter(ModelSecurity security) {
		_security = Objects.requireNonNull(security, "Model security must not be null.");
	}

	/**
	 * The read filter of the run the given tool call belongs to.
	 *
	 * <p>
	 * There is no permissive fallback. A call that cannot name the principal it is serving would have to
	 * disclose everything or nothing, and either answer would be wrong, so it is refused instead - the
	 * same treatment {@code ViewDocumentTool} and the TL-Script commit gate give a context-less call.
	 * </p>
	 *
	 * @param context
	 *        The context the tool was invoked with.
	 * @throws IllegalStateException
	 *         If the context is not the {@link ToolContext} of an agent run.
	 */
	public static ReadFilter of(ToolExecutionContext context) {
		if (context instanceof ToolContext toolContext) {
			return new ReadFilter(toolContext.modelSecurity());
		}
		throw new IllegalStateException("What a tool may disclose is decided against the run's"
			+ " principal, and this call has no run to ask. Execute the tool with the ToolContext of an"
			+ " agent run.");
	}

	/**
	 * The read filter for the given rights.
	 *
	 * <p>
	 * For the callers that already hold a {@link ModelSecurity} - the ones reached from a
	 * {@link com.top_logic.ai.core.agent.SecurityContext} rather than from a tool context - and for
	 * tests, which pass {@link ModelSecurity#UNCHECKED}.
	 * </p>
	 */
	public static ReadFilter forSecurity(ModelSecurity security) {
		return new ReadFilter(security);
	}

	/**
	 * The rights every decision of this filter is made against.
	 */
	public ModelSecurity security() {
		return _security;
	}

	/**
	 * Whether the principal may discover the given object: whether its identity and its label may be
	 * disclosed.
	 *
	 * @see ModelSecurity#canDiscover(TLObject)
	 */
	public boolean canDiscover(TLObject obj) {
		return obj == null || _security.canDiscover(obj);
	}

	/**
	 * Whether the principal may read the given object, for an operation that needs more than its
	 * identity - e.g. evaluating a description of the object as a whole.
	 */
	public boolean canRead(TLObject obj) {
		return obj == null || _security.canRead(obj);
	}

	/**
	 * The subset of the given objects the principal may discover.
	 *
	 * <p>
	 * Apply this <b>before</b> paginating and before reporting a total count: a count taken over the
	 * unfiltered list discloses a cardinality the principal may not see.
	 * </p>
	 */
	public <T extends TLObject> List<T> discoverable(Collection<T> objects) {
		List<T> result = new ArrayList<>(objects.size());
		for (T obj : objects) {
			if (canDiscover(obj)) {
				result.add(obj);
			}
		}
		return result;
	}

	/**
	 * The given value with every object the principal may not discover replaced or removed, in the
	 * shape it arrived in.
	 *
	 * <p>
	 * Structure-preserving: a {@link TLObject} stays a {@link TLObject}, a {@link List} stays a list, a
	 * {@link Map} stays a map. An object the principal may not discover becomes the placeholder
	 * <code>{"_hidden": true}</code> in a collection and as the value of a map entry, and
	 * <code>null</code> at the top level; see the class comment. Use it when the value is handed on to
	 * something that renders model objects itself, and to anything that only needs the value pruned.
	 * Use {@link #disclose(Object)} when the result has to become JSON data.
	 * </p>
	 *
	 * <p>
	 * Returns the argument itself when nothing had to be removed, which is what lets a caller tell "was
	 * filtered" from "was already clean" by identity - the contract of the engine's
	 * {@link SearchExpression#filterSecurity(Object)}, kept so the two behave alike.
	 * </p>
	 *
	 * <p>
	 * A formatted text ({@link StructuredText}, also in several languages as
	 * {@link I18NStructuredText}) keeps a link to an object with a copy of its label and its identity.
	 * Each link to an object the principal may not discover becomes the placeholder of a masked element,
	 * see {@link TLObjectLinkUtil#maskLinksFor(String, java.util.function.Predicate)}.
	 * </p>
	 *
	 * @param value
	 *        Any value, including <code>null</code>.
	 * @return The filtered value; <code>null</code> for an object the principal may not discover.
	 */
	public Object visible(Object value) {
		if (value instanceof TLObject obj) {
			return canDiscover(obj) ? obj : null;
		}
		return visibleElement(value);
	}

	/**
	 * The given value with every object the principal may not discover removed: the filtered view of
	 * a value, as the secured evaluation of TL-Script delivers it.
	 *
	 * <p>
	 * Where {@link #visible(Object)} keeps the place of a hidden object with a placeholder - the masked
	 * view of a value, as a form field shows it - this drops it, as
	 * {@link SearchExpression#filterSecurity(Object)} does: an object the principal may not discover
	 * becomes <code>null</code>, it is left out of a collection, and a map entry whose key or value is
	 * such an object is left out. No placeholder is produced, so the size of a filtered collection is
	 * the number of discoverable elements. Links in a formatted text are masked as by
	 * {@link #visible(Object)}.
	 * </p>
	 *
	 * <p>
	 * For the result of a script, which must say what the script's own evaluation says: after this,
	 * {@link #disclose(Object)} has nothing left to replace.
	 * </p>
	 *
	 * @param value
	 *        Any value, including <code>null</code>.
	 * @return The filtered value; the argument itself when nothing had to be removed.
	 */
	public Object filtered(Object value) {
		return element(value, false);
	}

	/**
	 * {@link #visible(Object)} for a value that has a place in a structure: an object the principal
	 * may not discover becomes the {@link #PLACEHOLDER}.
	 */
	private Object visibleElement(Object value) {
		return element(value, true);
	}

	/**
	 * Whether the given value is an object the principal may not discover.
	 */
	private boolean isHidden(Object value) {
		return value instanceof TLObject obj && !canDiscover(obj);
	}

	/**
	 * The given value with every object the principal may not discover replaced by the
	 * {@link #PLACEHOLDER} (masked view) or removed (filtered view).
	 *
	 * @param masked
	 *        Whether an object the principal may not discover keeps its place as the placeholder;
	 *        otherwise it is removed, see {@link #filtered(Object)}.
	 */
	private Object element(Object value, boolean masked) {
		if (value == null) {
			return null;
		}
		if (value instanceof TLObject obj) {
			return canDiscover(obj) ? obj : (masked ? PLACEHOLDER : null);
		}
		if (value instanceof Collection<?> collection) {
			return visibleCollection(collection, masked);
		}
		if (value instanceof Map<?, ?> map) {
			return visibleMap(map, masked);
		}
		if (value.getClass().isArray() && value instanceof Object[] array) {
			// Arrays reach the tool layer only from a script result; the JSON rendering treats them
			// as sequences, so the filtered form is a list.
			return visibleCollection(Arrays.asList(array), masked);
		}
		if (value instanceof StructuredText text) {
			return visibleText(text);
		}
		if (value instanceof I18NStructuredText text) {
			return visibleTexts(text);
		}
		return value;
	}

	private StructuredText visibleText(StructuredText text) {
		String source = text.getSourceCode();
		String masked = TLObjectLinkUtil.maskLinksFor(source, this::canDiscover);
		return masked == source ? text : new StructuredText(masked, text.getImages());
	}

	private I18NStructuredText visibleTexts(I18NStructuredText texts) {
		Map<Locale, StructuredText> visible = new HashMap<>();
		boolean changed = false;
		for (Map.Entry<Locale, StructuredText> entry : texts.getEntries().entrySet()) {
			StructuredText text = entry.getValue();
			StructuredText visibleText = visibleText(text);
			changed |= visibleText != text;
			visible.put(entry.getKey(), visibleText);
		}
		return changed ? new I18NStructuredText(visible) : texts;
	}

	private Object visibleCollection(Collection<?> value, boolean masked) {
		if (value.isEmpty()) {
			return value;
		}
		List<Object> filtered = new ArrayList<>(value.size());
		boolean changed = false;
		boolean hidden = false;
		for (Object element : value) {
			if (!masked && isHidden(element)) {
				// The filtered view: the element goes.
				changed = true;
				continue;
			}
			Object visible = element(element, masked);
			// The element keeps its place: as itself, with something inside it filtered, or as the
			// placeholder of an object the principal may not discover.
			filtered.add(visible);
			if (visible != element) {
				changed = true;
				hidden |= visible == PLACEHOLDER;
			}
		}
		if (!changed) {
			return value;
		}
		if (value instanceof Set<?> && !(value instanceof RandomAccess) && !hidden) {
			// The shape of a set is kept unless it holds placeholders, which a set would merge.
			return value instanceof LinkedHashSet<?> ? new LinkedHashSet<>(filtered) : new HashSet<>(filtered);
		}
		return filtered;
	}

	private Object visibleMap(Map<?, ?> value, boolean masked) {
		if (value.isEmpty()) {
			return value;
		}
		Map<Object, Object> filtered =
			value instanceof LinkedHashMap<?, ?> ? new LinkedHashMap<>() : new HashMap<>();
		boolean changed = false;
		for (Map.Entry<?, ?> entry : value.entrySet()) {
			Object key = entry.getKey();
			Object entryValue = entry.getValue();
			Object visibleKey = visible(key);
			if (visibleKey == null && key != null) {
				// The entry is keyed by an object the principal may not discover. A placeholder key
				// would collide with the one of the next such entry, so the entry goes.
				changed = true;
				continue;
			}
			if (!masked && isHidden(entryValue)) {
				// The filtered view: an entry whose value the principal may not discover goes.
				changed = true;
				continue;
			}
			// In the masked view, a value the principal may not discover keeps its entry, as the
			// placeholder.
			Object visibleValue = element(entryValue, masked);
			if (visibleKey != key || visibleValue != entryValue) {
				changed = true;
			}
			filtered.put(visibleKey, visibleValue);
		}
		return changed ? filtered : value;
	}

	/**
	 * The given value as JSON-compatible data, with every object the principal may not discover
	 * replaced by the placeholder <code>{"_hidden": true}</code> or removed, see {@link #visible(Object)}.
	 *
	 * <p>
	 * Strings and booleans stay themselves, a number with a fractional part stays itself and a whole
	 * one becomes a whole number (TL-Script computes in {@link Double}, and {@code 2.0} is not what the
	 * model should read for a count). A {@link Date} or {@link Calendar} becomes an ISO 8601 text, see
	 * {@link #isoDate(Date)}. Collections and arrays become {@link List}s, maps become {@link Map}s
	 * keyed by strings, and a discoverable {@link TLObject} - a classifier of an enumeration included -
	 * becomes its identity: {@link #TID}, {@link #TYPE} and {@link #DISPLAY}. An object the principal
	 * may not discover becomes the placeholder, also at the top level. Anything else becomes its
	 * {@code toString()}.
	 * </p>
	 *
	 * <p>
	 * Every object disclosed this way is put on the run's reading list, see
	 * {@link #shown(TLObject, String...)}.
	 * </p>
	 *
	 * @param value
	 *        Any value, including <code>null</code>.
	 * @return JSON-compatible data.
	 */
	public Object disclose(Object value) {
		// Filter first, convert second: after the filter nothing left in the graph is undiscoverable, so
		// the conversion has no security decision to make and cannot get one wrong.
		return asJsonData(visibleElement(value));
	}

	/**
	 * {@link #disclose(Object)} for a result that may be a long list, of which only the first entries
	 * are written out.
	 *
	 * <p>
	 * A list with more than <code>limit</code> entries becomes an object with the shown
	 * entries under {@link #ITEMS} and the number of all entries under {@link #TOTAL}, so
	 * that the model knows that it reads a part only. Anything else is disclosed as by
	 * {@link #disclose(Object)}. The total is taken after filtering - a count over the unfiltered list
	 * would disclose a cardinality the principal may not see - and only the shown entries are put on
	 * the reading list.
	 * </p>
	 *
	 * @param value
	 *        Any value, including <code>null</code>.
	 * @param limit
	 *        How many entries of a list are written out at most.
	 * @return JSON-compatible data.
	 */
	public Object disclose(Object value, int limit) {
		Object visible = visibleElement(value);
		if (visible instanceof Collection<?> many && many.size() > limit) {
			List<Object> items = new ArrayList<>(limit);
			for (Object element : many) {
				if (items.size() == limit) {
					break;
				}
				items.add(asJsonData(element));
			}
			Map<String, Object> result = new LinkedHashMap<>();
			result.put(ITEMS, items);
			result.put(TOTAL, many.size());
			return result;
		}
		return asJsonData(visible);
	}

	/**
	 * The given value {@link #disclose(Object) disclosed} as JSON text,
	 * {@link #marked(String, String) marked} as business data.
	 *
	 * <p>
	 * The output path of every tool result that reports model data: one value is a JSON value, a list
	 * an array, a dictionary an object, and every model object in it its identity.
	 * </p>
	 *
	 * @param source
	 *        What produced the value, for the envelope's {@code source} attribute. Never business
	 *        data - see {@link #marked(String, String)}.
	 * @param value
	 *        Any value, including <code>null</code>.
	 * @return The marked JSON; never {@code null}.
	 */
	public String markedJson(String source, Object value) {
		return marked(source, json(disclose(value)));
	}

	/**
	 * {@link #markedJson(String, Object)} for a result that may be a long list, cut as by
	 * {@link #disclose(Object, int)}.
	 *
	 * @param source
	 *        What produced the value, for the envelope's {@code source} attribute.
	 * @param value
	 *        Any value, including <code>null</code>.
	 * @param limit
	 *        How many entries of a list are written out at most.
	 * @return The marked JSON; never {@code null}.
	 */
	public String markedJson(String source, Object value, int limit) {
		return marked(source, json(disclose(value, limit)));
	}

	/**
	 * The identity of the given object as JSON text, for a text that names an object - a selection in
	 * a prompt, a refusal, the subject of a conversation.
	 *
	 * <p>
	 * The same {@link #TID}, {@link #TYPE} and {@link #DISPLAY} every JSON result discloses, so the
	 * model reads one form for an object wherever it meets one, and the object is put on the run's
	 * reading list like every other disclosed object.
	 * </p>
	 *
	 * <p>
	 * <b>Disclosure.</b> The identity is business data, so this is only ever called on an object that
	 * has already passed {@link #canDiscover(TLObject)}.
	 * </p>
	 *
	 * @param obj
	 *        The object to name; must be one the principal may discover.
	 * @return The JSON text; the JSON literal {@code null} for no object.
	 */
	public static String identityJson(TLObject obj) {
		return identityJson(obj, null);
	}

	/**
	 * {@link #identityJson(TLObject)} with the name a page configured for the object as its
	 * {@link #DISPLAY}.
	 *
	 * @param obj
	 *        The object to name; must be one the principal may discover.
	 * @param display
	 *        What to call the object; {@code null} for its label.
	 * @return The JSON text; the JSON literal {@code null} for no object.
	 */
	public static String identityJson(TLObject obj, String display) {
		return json(obj == null ? null : identity(obj, display));
	}

	/**
	 * The given JSON-compatible data - as {@link #disclose(Object)} produces it - as JSON text.
	 *
	 * @param data
	 *        {@link Map}s keyed by strings, {@link List}s, strings, numbers, booleans and
	 *        <code>null</code>.
	 * @return The JSON text.
	 */
	public static String json(Object data) {
		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			JsonUtil.writeJsonValue(json, data);
		} catch (IOException ex) {
			throw new UncheckedIOException("Writing to a string buffer failed.", ex);
		}
		return buffer.toString();
	}

	/**
	 * A point in time as ISO 8601 text.
	 *
	 * <p>
	 * A day - a value exactly at midnight in the {@link TimeZones#systemTimeZone() system time zone},
	 * where the application keeps date values - is written as that day: {@code 2026-11-14}. Every
	 * other value is written in the user's time zone with seconds and offset:
	 * {@code 2026-11-14T13:05:00+01:00}.
	 * </p>
	 *
	 * @param date
	 *        The point in time to write.
	 * @return The ISO 8601 text.
	 */
	public static String isoDate(Date date) {
		ZonedDateTime system = date.toInstant().atZone(TimeZones.systemTimeZone().toZoneId());
		if (system.toLocalTime().equals(LocalTime.MIDNIGHT)) {
			return system.toLocalDate().toString();
		}
		return DATE_TIME.format(date.toInstant().atZone(ThreadContext.getTimeZone().toZoneId()));
	}

	private Object asJsonData(Object value) {
		if (value == null) {
			return null;
		}
		if (value instanceof Double || value instanceof Float) {
			double number = ((Number) value).doubleValue();
			if (number == Math.rint(number) && Math.abs(number) <= Long.MAX_VALUE) {
				return (long) number;
			}
			return value;
		}
		if (value instanceof String || value instanceof Number || value instanceof Boolean) {
			return value;
		}
		if (value instanceof Date date) {
			return isoDate(date);
		}
		if (value instanceof Calendar calendar) {
			return isoDate(calendar.getTime());
		}
		if (value instanceof TLObject obj) {
			return identity(obj, labelOf(obj));
		}
		if (value instanceof Collection<?> collection) {
			List<Object> result = new ArrayList<>(collection.size());
			for (Object element : collection) {
				result.add(asJsonData(element));
			}
			return result;
		}
		if (value instanceof Map<?, ?> map) {
			Map<String, Object> result = new LinkedHashMap<>();
			for (Map.Entry<?, ?> entry : map.entrySet()) {
				result.put(String.valueOf(entry.getKey()), asJsonData(entry.getValue()));
			}
			return result;
		}
		if (value.getClass().isArray() && value instanceof Object[] array) {
			return asJsonData(Arrays.asList(array));
		}
		return String.valueOf(value);
	}

	/**
	 * The identity a discoverable object discloses.
	 *
	 * <p>
	 * All three fields are disclosure: the label is business data, and the identifier plus the type
	 * disclose that an object of that type exists. So they are one decision, taken in {@link #visible},
	 * rather than three fields a caller assembles - which is why this is private and why nothing outside
	 * this class writes {@link #TID}, {@link #TYPE} or {@link #DISPLAY}.
	 * </p>
	 */
	private static Map<String, Object> identity(TLObject obj, String display) {
		Map<String, Object> result = new LinkedHashMap<>();
		String id = idOf(obj);
		if (id == null && obj.tTransient()) {
			// No identifier a later call could resolve; the model is told why it gets none.
			result.put(TRANSIENT, Boolean.TRUE);
		} else {
			result.put(TID, id);
		}
		TLStructuredType type = obj.tType();
		result.put(TYPE, type == null ? null : TLModelUtil.qualifiedName(type));
		String label = display != null ? display : label(obj);
		result.put(DISPLAY, label);
		read(obj, id, label);
		return result;
	}

	/**
	 * What the given object is called: its label. An object that the open transaction left without a
	 * label is called by its {@link FormerLabel}, if the principal could discover the object with it.
	 * Without that, the object is called by its type and identifier, so the text is never empty.
	 *
	 * @param obj
	 *        The object to name; must be one the principal may discover.
	 */
	public String labelOf(TLObject obj) {
		String label = StringServices.nonEmpty(MetaLabelProvider.INSTANCE.getLabel(obj));
		String former = label != null ? label : FormerLabel.get(obj, _security::canDiscover);
		return former != null ? former : typeAndId(obj);
	}

	/** {@link #labelOf(TLObject)} where the rights of the principal are not at hand. */
	private static String label(TLObject obj) {
		String label = StringServices.nonEmpty(MetaLabelProvider.INSTANCE.getLabel(obj));
		return label != null ? label : typeAndId(obj);
	}

	private static String typeAndId(TLObject obj) {
		TLStructuredType type = obj.tType();
		String name = type == null ? "" : TLModelUtil.qualifiedName(type);
		String id = idOf(obj);
		return id == null ? name : (name + " " + id).strip();
	}

	/**
	 * Puts an object whose identity the model is shown on the run's reading list.
	 *
	 * <p>
	 * Here, because this is where an object becomes something the model sees: every rendering that
	 * discloses an identifier goes through {@link #identity(TLObject, String)} - also behind
	 * {@link #identityJson(TLObject)},
	 * so every read tool registers what it showed without a line of its own, and the answer may point
	 * at it with {@code [label](tl:id)}. Outside a tool call nothing is bound and nothing is recorded.
	 * </p>
	 */
	private static void read(TLObject obj, String id, String label, String... aliases) {
		if (id == null || ReadingListBinding.current() == null) {
			return;
		}
		ReadingListBinding.read(ReadSource.of(CitationKinds.objectKind(obj), id, label), aliases);
	}

	/**
	 * Records that a tool showed the model this object in a rendering of its own - a DTO that writes
	 * the identifier itself, the text of one of its attributes - so that the answer may cite it.
	 *
	 * <p>
	 * A rendering through this class records it already; this is for the tools that only ask this
	 * class whether they may show the object.
	 * </p>
	 *
	 * @param obj
	 *        The object shown; must be one the principal may discover.
	 * @param aliases
	 *        Further identifiers the model was shown for it, e.g. the one it asked by.
	 */
	public static void shown(TLObject obj, String... aliases) {
		if (obj == null) {
			return;
		}
		read(obj, idOf(obj), label(obj), aliases);
	}

	/**
	 * {@link #shown(TLObject, String...)} for a tool that showed the model a text of the object - a
	 * document body, a stored note - against which a passage the answer quotes can be checked.
	 *
	 * @param obj
	 *        The object shown; must be one the principal may discover.
	 * @param text
	 *        What of it the model read.
	 * @param aliases
	 *        Further identifiers the model was shown for it.
	 */
	public static void shownWithText(TLObject obj, String text, String... aliases) {
		String id = idOf(obj);
		if (id == null || ReadingListBinding.current() == null) {
			return;
		}
		ReadingListBinding.read(ReadSource.of(CitationKinds.objectKind(obj), id,
			label(obj)).withText(text), aliases);
	}

	/**
	 * The attributes of the given object the principal may read, as JSON-compatible data.
	 *
	 * <p>
	 * Each attribute is decided by its own read right: an attribute the principal may not read is
	 * absent from the result and the object still renders with the rest. The principal need not be
	 * allowed to read the object as a whole - an object they may only discover reports the attributes
	 * granted to them. A referenced object the principal may not discover is reported as the
	 * placeholder <code>{"_hidden": true}</code>, see {@link #disclose(Object)}.
	 * </p>
	 *
	 * @param obj
	 *        The object to describe.
	 * @return The readable attributes by name, or <code>null</code> if the principal may not discover
	 *         the object - in which case nothing about it may be reported, not even that it exists.
	 */
	public Map<String, Object> attributesOf(TLObject obj) {
		if (obj == null || !_security.canDiscover(obj)) {
			return null;
		}
		TLStructuredType type = obj.tType();
		if (type == null) {
			return Map.of();
		}
		Map<String, Object> result = new LinkedHashMap<>();
		for (TLStructuredTypePart part : type.getAllParts()) {
			if (!_security.canRead(obj, part)) {
				continue;
			}
			result.put(part.getName(), disclose(obj.tValue(part)));
		}
		return result;
	}

	/**
	 * The identifier the identity of an object discloses as {@link #TID} and the tools read back, or
	 * {@code null} for an object that has none.
	 *
	 * @param obj
	 *        Any object, including <code>null</code>.
	 * @return The external form of the object key, e.g. {@code "GenericObject:5371"}.
	 */
	public static String idOf(TLObject obj) {
		ObjectKey key = obj == null ? null : obj.tId();
		return key == null ? null : key.asString();
	}

	/**
	 * The given rendering of already-disclosed model data, marked as business data the model must not
	 * take instructions from.
	 *
	 * <p>
	 * <b>Why this is here.</b> Read rights decide <em>which</em> business data the model gets to see;
	 * they say nothing about <em>what it is</em>. And what it is, on the production side, is the
	 * agent's largest untrusted input: the free text in a shared record was written by some other end
	 * user of the application, who is not the principal this run serves. So every rendering that
	 * leaves this class carries the same envelope a fetched web page carries, from the same
	 * {@link UntrustedEnvelope}, and so falls under the standing rule the system prompt states once
	 * per run. It is marked here rather than in each tool for the reason the filtering is here - three
	 * tools each writing their own were three tools each forgetting.
	 * </p>
	 *
	 * <p>
	 * Static because marking takes no security decision: it is the label on what the decisions already
	 * produced, and a caller holding a rendering has, by construction, already asked a filter what it
	 * may contain.
	 * </p>
	 *
	 * @param source
	 *        What produced the payload, for the envelope's {@code source} attribute. Never business
	 *        data: it sits in the tool's own framing, outside the read filter's reach.
	 * @param rendered
	 *        The disclosed payload, JSON or text. May be {@code null}.
	 * @return The marked payload; never {@code null}.
	 * @see UntrustedEnvelope#MODEL_DATA
	 */
	public static String marked(String source, String rendered) {
		return UntrustedEnvelope.MODEL_DATA.wrap(source, rendered);
	}
}
