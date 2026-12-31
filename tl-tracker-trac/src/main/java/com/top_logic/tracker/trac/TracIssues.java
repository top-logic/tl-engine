/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.trac;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.tracker.AttachmentName;
import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueAttachment;
import com.top_logic.tracker.IssueChange;
import com.top_logic.tracker.IssueComment;
import com.top_logic.tracker.IssueLabel;
import com.top_logic.tracker.IssueState;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.trac.TracClient.Fault;
import com.top_logic.util.error.TopLogicException;

/**
 * The tickets of one component of a Trac as {@link IssueTracker}, through its XML-RPC interface.
 *
 * <p>
 * The mapping:
 * </p>
 * <ul>
 * <li>An issue is a ticket of the component, its number the ID of the ticket. The IDs are numbered
 * across all components of the Trac; a ticket of another component is not found.</li>
 * <li>Title, description and author are summary, description and reporter of the ticket; the page
 * of an issue is {@code <url>/ticket/<id>}.</li>
 * <li>Labels are the keywords of the ticket. Keywords are free text, separated by spaces or commas:
 * a name is a label unless it is empty or contains a {@link #KEYWORD_SEPARATORS separator}
 * ({@link #unknownLabels(List)}); there is nothing to create ({@link #ensureLabels(List)}), and the
 * labels of the component are the keywords its tickets have. A change of the labels sets the
 * keywords of the ticket to them, separated by spaces, and leaves the other fields as they are.</li>
 * <li>{@link IssueState#OPEN} is every status but {@link #STATUS_CLOSED}. Closing applies the action
 * of the workflow available to the ticket that resolves it, with the resolution
 * {@link #RESOLUTION_FIXED} (in the default workflow {@code resolve} with
 * {@code action_resolve_resolve_resolution=fixed}); opening again applies {@link #ACTION_REOPEN}; a
 * comment and any other change apply {@link #ACTION_LEAVE}. A workflow without such an action is
 * refused with the reason.</li>
 * <li>A comment is a comment of the ticket, its ID the number of the comment in the ticket.</li>
 * <li>An attachment is an attachment of the ticket. Trac keeps a file whose name is taken under
 * another one, e.g. {@code log.2.txt}. The limit {@code max_size} of the attachments of Trac applies
 * to its web pages only, not to the XML-RPC interface; a web server in front of it may refuse a
 * large file.</li>
 * </ul>
 */
final class TracIssues implements IssueTracker {

	/** Field of a ticket: its title. */
	static final String FIELD_SUMMARY = "summary";

	/** Field of a ticket: its description. */
	static final String FIELD_DESCRIPTION = "description";

	/** Field of a ticket: its component. */
	static final String FIELD_COMPONENT = "component";

	/** Field of a ticket: its keywords. */
	static final String FIELD_KEYWORDS = "keywords";

	/** Field of a ticket: its status. */
	static final String FIELD_STATUS = "status";

	/** Field of a ticket: who filed it. */
	static final String FIELD_REPORTER = "reporter";

	/** Field of a ticket: when it was filed. */
	static final String FIELD_TIME = "time";

	/** Field of a ticket: when it was changed last. */
	static final String FIELD_CHANGETIME = "changetime";

	/** Attribute of {@link TracClient#TICKET_UPDATE}: the action of the workflow. */
	static final String ATTRIBUTE_ACTION = "action";

	/** Attribute of {@link TracClient#TICKET_UPDATE}: the time stamp of the ticket as read. */
	static final String ATTRIBUTE_TS = "_ts";

	/** The status of a closed ticket. */
	static final String STATUS_CLOSED = "closed";

	/** The resolution of a ticket an issue closed as done gets. */
	static final String RESOLUTION_FIXED = "fixed";

	/** Suffix of the input field of an action setting the resolution of a ticket. */
	static final String RESOLUTION_FIELD_SUFFIX = "_resolve_resolution";

	/** The action of the workflow opening a closed ticket again. */
	static final String ACTION_REOPEN = "reopen";

	/** The action of the workflow keeping the state of a ticket. */
	static final String ACTION_LEAVE = "leave";

	/** The field of the change log of a ticket holding a comment. */
	static final String CHANGE_COMMENT = "comment";

	/** The characters separating the keywords of a ticket. */
	static final String KEYWORD_SEPARATORS = " ,";

	/** Path of the page of a ticket below the URL of the environment. */
	static final String TICKET_PATH = "ticket/";

	/** Path of the page of the attachments of the tickets below the URL of the environment. */
	static final String ATTACHMENT_PATH = "attachment/ticket/";

	/**
	 * Value of the parameter {@code replace} of {@link TracClient#TICKET_PUT_ATTACHMENT}: an
	 * attachment of the same name is kept. By default, Trac replaces it.
	 */
	private static final Boolean KEEP_EXISTING = Boolean.FALSE;

	private static final Pattern KEYWORD_SPLIT = Pattern.compile("[\\s,]+");

	private static final String QUERY_SEPARATOR = "&";

	/** Operator of a query: the field contains the value, in any case. */
	private static final String CONTAINS = "~=";

	private static final String QUERY_ALL = "max=0";

	private static final String QUERY_ORDER = "order=id&desc=1";

	private final TracClient _client;

	private final String _component;

	/**
	 * Creates the tracker of the tickets of the given component.
	 */
	TracIssues(TracClient client, String component) {
		_client = client;
		_component = component;
	}

	@Override
	public String name() {
		return _component;
	}

	@Override
	public String id() {
		return _client.url() + "#component=" + _component;
	}

	@Override
	public List<String> labels() {
		TreeSet<String> result = new TreeSet<>();
		for (Map<String, Object> ticket : tickets(ids(null, List.of(), null, null))) {
			result.addAll(keywords(ticket));
		}
		return new ArrayList<>(result);
	}

	/**
	 * A name is a label unless it is empty or contains a separator of keywords.
	 */
	@Override
	public List<String> unknownLabels(List<String> names) {
		List<String> result = new ArrayList<>();
		for (String name : names) {
			if (!isKeyword(name) && !result.contains(name)) {
				result.add(name);
			}
		}
		return result;
	}

	private static boolean isKeyword(String name) {
		if (name == null || name.isBlank()) {
			return false;
		}
		for (int n = 0; n < name.length(); n++) {
			char c = name.charAt(n);
			if (Character.isWhitespace(c) || KEYWORD_SEPARATORS.indexOf(c) >= 0) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Keywords are free text: there is nothing to create.
	 */
	@Override
	public List<String> ensureLabels(List<IssueLabel> labels) {
		return List.of();
	}

	@Override
	public List<Issue> list(IssueState state, List<String> labels, int page, int limit) {
		List<Integer> ids = ids(state, labels, null, null);
		int skip = (page - 1) * limit;
		List<Issue> result = new ArrayList<>();
		if (labels.isEmpty()) {
			int from = Math.min(skip, ids.size());
			for (Map<String, Object> ticket : tickets(ids.subList(from, Math.min(from + limit, ids.size())))) {
				result.add(summary(ticket));
			}
			return result;
		}
		for (int from = 0; from < ids.size() && result.size() < limit; from += MAX_PAGE_SIZE) {
			for (Map<String, Object> ticket : tickets(ids.subList(from, Math.min(from + MAX_PAGE_SIZE, ids.size())))) {
				if (!keywords(ticket).containsAll(labels)) {
					continue;
				}
				if (skip > 0) {
					skip--;
				} else if (result.size() < limit) {
					result.add(summary(ticket));
				}
			}
		}
		return result;
	}

	/**
	 * Searches summary and description, newest first.
	 */
	@Override
	public List<Issue> search(String text, IssueState state, int page, int limit) {
		String value = text.strip();
		Set<Integer> found = new TreeSet<>(Comparator.reverseOrder());
		found.addAll(ids(state, List.of(), FIELD_SUMMARY, value));
		found.addAll(ids(state, List.of(), FIELD_DESCRIPTION, value));
		return tickets(found.stream().skip((page - 1L) * limit).limit(limit).toList()).stream()
			.map(this::issue)
			.toList();
	}

	@Override
	public Issue get(int number) {
		return issue(ticket(number));
	}

	@Override
	public List<IssueComment> comments(int number) {
		ticket(number);
		Object[] changes;
		try {
			changes = _client.array(_client.invoke(TracClient.TICKET_CHANGE_LOG, Integer.valueOf(number)));
		} catch (Fault ex) {
			throw refusal(ex, number);
		}
		List<IssueComment> result = new ArrayList<>();
		long index = 0;
		for (Object change : changes) {
			Object[] entry = _client.array(change);
			// [time, author, field, oldvalue, newvalue, permanent]
			if (entry.length < 5 || !CHANGE_COMMENT.equals(entry[2])) {
				continue;
			}
			index++;
			String body = text(entry[4]);
			if (body.isBlank()) {
				continue;
			}
			result.add(new IssueComment(commentNumber(entry[3], index), String.valueOf(entry[1]), body,
				instant(entry[0])));
		}
		return result;
	}

	/**
	 * The number of a comment of a ticket: the last part of what Trac records as the old value of the
	 * comment, e.g. {@code 3} or {@code 2.3} for an answer to comment 2.
	 */
	private static long commentNumber(Object recorded, long index) {
		String value = recorded == null ? "" : recorded.toString();
		String last = value.substring(value.lastIndexOf('.') + 1);
		try {
			return Long.parseLong(last);
		} catch (NumberFormatException ex) {
			return index;
		}
	}

	@Override
	public Issue create(String title, String body, List<String> labels) {
		checkComponent();
		Map<String, Object> attributes = new LinkedHashMap<>();
		attributes.put(FIELD_COMPONENT, _component);
		attributes.put(FIELD_KEYWORDS, String.join(" ", labels));
		Object id;
		try {
			id = _client.invoke(TracClient.TICKET_CREATE, title, body, attributes);
		} catch (Fault ex) {
			throw refusal(ex, 0);
		}
		if (!(id instanceof Integer number)) {
			throw _client.unexpected(String.valueOf(id));
		}
		return get(number.intValue());
	}

	@Override
	public IssueComment comment(int number, String body) {
		Map<String, Object> ticket = ticket(number);
		update(number, ticket, body, leave(number), new LinkedHashMap<>());
		List<IssueComment> comments = comments(number);
		if (comments.isEmpty()) {
			throw _client.unexpected(TracClient.TICKET_CHANGE_LOG);
		}
		return comments.get(comments.size() - 1);
	}

	@Override
	public Issue update(int number, IssueChange change) {
		Map<String, Object> ticket = ticket(number);
		Map<String, Object> attributes = new LinkedHashMap<>();
		if (change.title() != null) {
			attributes.put(FIELD_SUMMARY, change.title());
		}
		if (change.body() != null) {
			attributes.put(FIELD_DESCRIPTION, change.body());
		}
		if (change.labels() != null) {
			attributes.put(FIELD_KEYWORDS, String.join(" ", change.labels()));
		}
		boolean closed = STATUS_CLOSED.equals(ticket.get(FIELD_STATUS));
		Map<String, Object> action;
		if (change.state() == IssueState.CLOSED && !closed) {
			action = resolve(number);
		} else if (change.state() == IssueState.OPEN && closed) {
			action = reopen(number);
		} else {
			action = leave(number);
		}
		update(number, ticket, "", action, attributes);
		return get(number);
	}

	/**
	 * Every Trac takes attachments.
	 */
	@Override
	public boolean acceptsAttachments() {
		return true;
	}

	@Override
	public IssueAttachment attach(int number, BinaryData file) {
		ticket(number);
		byte[] content;
		try (InputStream stream = file.getStream()) {
			content = stream.readAllBytes();
		} catch (IOException ex) {
			throw new UncheckedIOException("Cannot read the file to attach.", ex);
		}
		Object name;
		try {
			name = _client.request(TracClient.TICKET_PUT_ATTACHMENT, Integer.valueOf(number), AttachmentName.of(file), "",
				content, KEEP_EXISTING);
		} catch (RequestFailure ex) {
			throw _client.attachmentRefusal(ex, _component, AttachmentName.of(file));
		}
		return new IssueAttachment(name.toString(), _client.url() + ATTACHMENT_PATH + number + "/"
			+ URLEncoder.encode(name.toString(), StandardCharsets.UTF_8).replace("+", "%20"));
	}

	private void update(int number, Map<String, Object> ticket, String comment, Map<String, Object> action,
			Map<String, Object> attributes) {
		attributes.putAll(action);
		attributes.put(ATTRIBUTE_TS, ticket.get(ATTRIBUTE_TS));
		try {
			_client.invoke(TracClient.TICKET_UPDATE, Integer.valueOf(number), comment, attributes);
		} catch (Fault ex) {
			throw refusal(ex, number);
		}
	}

	/**
	 * The action of the workflow available to the ticket that resolves it as fixed, with the input
	 * setting the resolution.
	 */
	private Map<String, Object> resolve(int number) {
		for (Object entry : actions(number)) {
			// [action, label, hints, [[name, value, [options]], ...]]
			Object[] action = _client.array(entry);
			if (action.length < 4) {
				continue;
			}
			for (Object input : _client.array(action[3])) {
				Object[] field = _client.array(input);
				if (field.length >= 3 && String.valueOf(field[0]).endsWith(RESOLUTION_FIELD_SUFFIX)
					&& Arrays.asList(_client.array(field[2])).contains(RESOLUTION_FIXED)) {
					Map<String, Object> result = new LinkedHashMap<>();
					result.put(ATTRIBUTE_ACTION, String.valueOf(action[0]));
					result.put(String.valueOf(field[0]), RESOLUTION_FIXED);
					return result;
				}
			}
		}
		throw new TopLogicException(I18NConstants.ERROR_NO_RESOLVE_ACTION__TICKET.fill(Integer.valueOf(number)));
	}

	private Map<String, Object> reopen(int number) {
		return named(number, ACTION_REOPEN, I18NConstants.ERROR_NO_REOPEN_ACTION__TICKET.fill(Integer.valueOf(number)));
	}

	private Map<String, Object> leave(int number) {
		return named(number, ACTION_LEAVE, I18NConstants.ERROR_NO_LEAVE_ACTION__TICKET.fill(Integer.valueOf(number)));
	}

	private Map<String, Object> named(int number, String name, com.top_logic.basic.util.ResKey missing) {
		for (Object entry : actions(number)) {
			Object[] action = _client.array(entry);
			if (action.length > 0 && name.equals(action[0])) {
				Map<String, Object> result = new LinkedHashMap<>();
				result.put(ATTRIBUTE_ACTION, name);
				return result;
			}
		}
		throw new TopLogicException(missing);
	}

	private Object[] actions(int number) {
		try {
			return _client.array(_client.invoke(TracClient.TICKET_GET_ACTIONS, Integer.valueOf(number)));
		} catch (Fault ex) {
			throw refusal(ex, number);
		}
	}

	/**
	 * Refuses the component of this tracker unless the Trac has it.
	 */
	private void checkComponent() {
		try {
			_client.invoke(TracClient.COMPONENT_GET, _component);
		} catch (Fault ex) {
			if (ex.status() == TracClient.FAULT_NOT_FOUND) {
				throw new TopLogicException(com.top_logic.tracker.I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE
					.fill(_client.url(), _component));
			}
			throw refusal(ex, 0);
		}
	}

	/**
	 * The IDs of the tickets of the component in the given state, newest first, that may have the
	 * given keywords; the query of Trac matches parts of keywords, the caller checks them.
	 *
	 * @param field
	 *        The field that contains the given text, {@code null} for no condition.
	 */
	private List<Integer> ids(IssueState state, List<String> labels, String field, String text) {
		StringBuilder query = new StringBuilder();
		query.append(QUERY_ORDER).append(QUERY_SEPARATOR).append(QUERY_ALL);
		query.append(QUERY_SEPARATOR).append(FIELD_COMPONENT).append('=').append(escape(_component));
		if (state == IssueState.OPEN) {
			query.append(QUERY_SEPARATOR).append(FIELD_STATUS).append("!=").append(STATUS_CLOSED);
		} else if (state == IssueState.CLOSED) {
			query.append(QUERY_SEPARATOR).append(FIELD_STATUS).append('=').append(STATUS_CLOSED);
		}
		for (String label : labels) {
			query.append(QUERY_SEPARATOR).append(FIELD_KEYWORDS).append(CONTAINS).append(escape(label));
		}
		if (field != null) {
			// At the end: a backslash at the end of the text would hide a separator behind it.
			query.append(QUERY_SEPARATOR).append(field).append(CONTAINS).append(escape(text));
		}
		Object[] answer;
		try {
			answer = _client.array(_client.invoke(TracClient.TICKET_QUERY, query.toString()));
		} catch (Fault ex) {
			throw refusal(ex, 0);
		}
		if (answer.length == 0) {
			checkComponent();
		}
		List<Integer> result = new ArrayList<>();
		for (Object id : answer) {
			if (!(id instanceof Integer number)) {
				throw _client.unexpected(String.valueOf(id));
			}
			result.add(number);
		}
		return result;
	}

	/**
	 * Escapes the characters of a value of the query language of Trac that would end it. A backslash
	 * before another character stands for itself.
	 */
	private static String escape(String value) {
		return value.replace("&", "\\&").replace("|", "\\|");
	}

	/**
	 * The tickets of the given IDs, in their order.
	 */
	private List<Map<String, Object>> tickets(List<Integer> ids) {
		List<Object[]> calls = new ArrayList<>();
		for (Integer id : ids) {
			calls.add(new Object[] { id });
		}
		List<Object> answers;
		try {
			answers = _client.multicall(TracClient.TICKET_GET, calls);
		} catch (Fault ex) {
			throw refusal(ex, 0);
		}
		List<Map<String, Object>> result = new ArrayList<>();
		for (int n = 0; n < answers.size(); n++) {
			Object answer = answers.get(n);
			if (answer instanceof Fault fault) {
				if (fault.status() == TracClient.FAULT_NOT_FOUND) {
					// Deleted since the query.
					continue;
				}
				throw refusal(fault, ids.get(n).intValue());
			}
			result.add(fields(answer));
		}
		return result;
	}

	/**
	 * The ticket of the given number with its fields and {@link #ATTRIBUTE_TS}.
	 *
	 * @throws TopLogicException
	 *         With {@link com.top_logic.tracker.I18NConstants#ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER}
	 *         if there is no such ticket in the component.
	 */
	private Map<String, Object> ticket(int number) {
		Map<String, Object> ticket;
		try {
			ticket = fields(_client.invoke(TracClient.TICKET_GET, Integer.valueOf(number)));
		} catch (Fault ex) {
			throw refusal(ex, number);
		}
		if (!_component.equals(ticket.get(FIELD_COMPONENT))) {
			throw notFound(number);
		}
		return ticket;
	}

	/**
	 * The fields of the answer {@code [id, time, changetime, attributes]} of
	 * {@link TracClient#TICKET_GET}, with the ID under {@link #ID}.
	 */
	@SuppressWarnings("unchecked")
	private Map<String, Object> fields(Object answer) {
		Object[] ticket = _client.array(answer);
		if (ticket.length < 4 || !(ticket[0] instanceof Integer) || !(ticket[3] instanceof Map<?, ?>)) {
			throw _client.unexpected(TracClient.TICKET_GET);
		}
		Map<String, Object> result = new LinkedHashMap<>((Map<String, Object>) ticket[3]);
		result.put(ID, ticket[0]);
		return result;
	}

	/**
	 * Key of the ID of a ticket in its {@link #fields(Object)}.
	 */
	private static final String ID = "id";

	private Issue issue(Map<String, Object> ticket) {
		int number = ((Integer) ticket.get(ID)).intValue();
		return new Issue(number, text(ticket.get(FIELD_SUMMARY)), text(ticket.get(FIELD_DESCRIPTION)),
			keywords(ticket), state(ticket), text(ticket.get(FIELD_REPORTER)), instant(ticket.get(FIELD_TIME)),
			instant(ticket.get(FIELD_CHANGETIME)), _client.url() + TICKET_PATH + number);
	}

	private Issue summary(Map<String, Object> ticket) {
		Issue issue = issue(ticket);
		return new Issue(issue.number(), issue.title(), "", issue.labels(), issue.state(), issue.author(),
			issue.createdAt(), issue.updatedAt(), issue.webUrl());
	}

	private static IssueState state(Map<String, Object> ticket) {
		return STATUS_CLOSED.equals(ticket.get(FIELD_STATUS)) ? IssueState.CLOSED : IssueState.OPEN;
	}

	private static List<String> keywords(Map<String, Object> ticket) {
		String keywords = text(ticket.get(FIELD_KEYWORDS)).strip();
		if (keywords.isEmpty()) {
			return List.of();
		}
		List<String> result = new ArrayList<>();
		for (String keyword : KEYWORD_SPLIT.split(keywords)) {
			if (!keyword.isEmpty() && !result.contains(keyword)) {
				result.add(keyword);
			}
		}
		return result;
	}

	/**
	 * A text of Trac, whose line ends are those of the web, {@code \r\n}.
	 */
	private static String text(Object value) {
		return value == null ? "" : value.toString().replace("\r\n", "\n");
	}

	private static Instant instant(Object value) {
		return value instanceof Date date ? date.toInstant() : null;
	}

	private TopLogicException notFound(int number) {
		return new TopLogicException(com.top_logic.tracker.I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER
			.fill(_component, Integer.valueOf(number)));
	}

	/**
	 * The refusal of a fault of the Trac.
	 *
	 * @param number
	 *        The ticket the call was about, 0 for none.
	 */
	private TopLogicException refusal(Fault fault, int number) {
		if (fault.status() == TracClient.FAULT_NOT_FOUND && number > 0) {
			return notFound(number);
		}
		return _client.refusal(fault, _component);
	}

}
