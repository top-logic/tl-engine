/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.jira;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.tracker.jira.JiraEdition;

/**
 * A fake Jira of one {@link JiraEdition edition} on the loopback address for the tests: projects,
 * issues, comments and the transitions of their workflows in memory, behind the operations of the
 * REST API the clients of {@code tl-tracker-jira} call.
 *
 * <p>
 * The answers are the examples Atlassian publishes for the operations ({@link JiraExamples}), with the
 * members the clients read set from the state of the server. For Jira Data Center, whose client is
 * generated from the description of version 2 of the API of Jira Cloud, the users have the members of
 * Data Center. The server information and the error answers are written by hand.
 * </p>
 *
 * <p>
 * It answers as Jira does, as far as the clients depend on it:
 * </p>
 * <ul>
 * <li>Jira Cloud below {@value #CLOUD_API}: HTTP basic authentication with e-mail address and API
 * token; descriptions and comments in the Atlassian Document Format (a text is refused with 400);
 * the search pages by tokens; a site also answers {@value #CLOUD_API_2}{@code serverInfo} with the
 * deployment type {@code Cloud}, and refuses a bearer token with 401.</li>
 * <li>Jira Data Center below {@value #CONTEXT_PATH}{@code rest/api/2/}: bearer authentication with a
 * personal access token; descriptions and comments as text (an object is refused with 400); the
 * search pages by {@code startAt}; a member of a request Data Center does not know is refused with
 * 400; the fields of an issue are one value separated by commas; another path, e.g. the REST API 3,
 * is not found.</li>
 * <li>Unknown credentials 401; the {@link #VIEWER} may read but not change (403); an unknown project
 * 404, in a query 400; an unknown issue 404; an issue {@link #move(String, String) moved} to another
 * project is answered under its new key; a label with white space 400; a transition missing a
 * required field of its screen 400.</li>
 * <li>A text search takes words only: a character with a meaning in the query is refused with 400. It
 * finds the issues with all words in the field.</li>
 * <li>An attachment needs the header {@value #TOKEN_HEADER} (403 without it) and the form field
 * {@code file}; one larger than {@link #MAX_ATTACHMENT} is refused with 413; switched off
 * ({@link #setAttachmentsEnabled(boolean)}), every one is refused with 403.</li>
 * </ul>
 */
public class JiraTestServer implements AutoCloseable {

	/**
	 * The loopback address the server listens on.
	 */
	public static final String LOOPBACK = "127.0.0.1";

	/**
	 * The context path of a Jira Data Center.
	 */
	public static final String CONTEXT_PATH = "/jira/";

	/** The REST API of Jira Cloud. */
	public static final String CLOUD_API = "/rest/api/3/";

	/** The REST API 2 of a Jira Cloud site. */
	public static final String CLOUD_API_2 = "/rest/api/2/";

	/** The REST API of Jira Data Center, below the context path. */
	public static final String DATACENTER_API = "rest/api/2/";

	/** The user of the connection: the user name (Data Center), the local part of the e-mail address. */
	public static final String USER = "ada";

	/** The display name of {@link #USER}. */
	public static final String USER_DISPLAY = "Ada Adams";

	/** The e-mail address of {@link #USER}. */
	public static final String USER_EMAIL = "ada@example.com";

	/** The API token or personal access token of {@link #USER}. */
	public static final String TOKEN = "jira-token-ada-4711";

	/** A user who may read but not change issues. */
	public static final String VIEWER = "viewer";

	/** The e-mail address of {@link #VIEWER}. */
	public static final String VIEWER_EMAIL = "viewer@example.com";

	/** The token of {@link #VIEWER}. */
	public static final String VIEWER_TOKEN = "jira-token-viewer-0815";

	/** The project of the tests with the standard workflow. */
	public static final String PROJECT = "ABC";

	/** The second project with the standard workflow. */
	public static final String OTHER_PROJECT = "OTH";

	/** A project whose workflow has no transition into a status of the category Done. */
	public static final String NO_DONE_PROJECT = "NODONE";

	/** A project whose transition into Done requires a field the clients do not know. */
	public static final String SCREEN_PROJECT = "SCREEN";

	/** The custom field the Done transition of {@link #SCREEN_PROJECT} requires. */
	public static final String SCREEN_FIELD = "customfield_10050";

	/** The size of the largest attachment. */
	public static final int MAX_ATTACHMENT = 1000;

	/** The header an attachment needs. */
	static final String TOKEN_HEADER = "X-Atlassian-Token";

	/** The largest page of a search, smaller than the one asked for. */
	private static final int MAX_PAGE = 7;

	/** A kind of project and account the descriptions do not list. */
	private static final String OTHER_KIND = "other-kind";

	/** The members Data Center knows in the body of a search. */
	private static final Set<String> SEARCH_MEMBERS =
		Set.of("jql", "startAt", "maxResults", "validateQuery", "fields", "expand");

	/** The members Data Center knows in the body of a change of an issue. */
	private static final Set<String> ISSUE_MEMBERS =
		Set.of("fields", "update", "transition", "historyMetadata", "properties");

	private static final Pattern SEARCH_WORDS = Pattern.compile("[\\p{L}\\p{N}'.,;_ ]+");

	private static final Pattern MULTIPART = Pattern.compile("multipart/form-data; ?(?:charset=[^;]*; ?)?boundary=\"?([^\";]+)\"?.*");

	private static final Pattern FILE_PART = Pattern.compile(
		"Content-Disposition: form-data; name=\"file\"; filename=\"([^\"]*)\"\r\nContent-Type: ([^\r]*).*", Pattern.DOTALL);

	private static final String JSON_TYPE = "application/json;charset=UTF-8";

	private static final DateTimeFormatter TIME =
		DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ").withZone(ZoneOffset.UTC);

	private static final Pattern JQL = Pattern.compile(
		"project = \"((?:[^\"\\\\]|\\\\.)*)\"(?: AND statusCategory (!=|=) 3)?((?: AND labels = \"(?:[^\"\\\\]|\\\\.)*\")*)"
			+ "(?: AND \\(summary ~ \"((?:[^\"\\\\]|\\\\.)*)\" OR description ~ \"((?:[^\"\\\\]|\\\\.)*)\"\\))? ORDER BY key DESC");

	private static final Pattern JQL_LABEL = Pattern.compile(" AND labels = \"((?:[^\"\\\\]|\\\\.)*)\"");

	private static final Pattern ISSUE_PATH = Pattern.compile("issue/([^/]+)(/comment|/transitions|/attachments)?");

	private static final Pattern PROJECT_PATH = Pattern.compile("project/([^/]+)");

	private static final String TRANSITION_FIELDS = "transitions.fields";

	private static final String RESOLUTION = "resolution";

	/**
	 * A status of the workflows.
	 */
	enum Status {
		TODO("10000", "To Do", 2, "new", "blue-gray"),
		IN_PROGRESS("3", "In Progress", 4, "indeterminate", "yellow"),
		DONE("10001", "Done", 3, "done", "green");

		final String _id;

		final String _name;

		final int _categoryId;

		final String _category;

		final String _color;

		Status(String id, String name, int categoryId, String category, String color) {
			_id = id;
			_name = name;
			_categoryId = categoryId;
			_category = category;
			_color = color;
		}
	}

	/**
	 * The workflow of a project.
	 */
	public enum Workflow {
		/** To Do, In Progress and Done, each reached from the others; Done requires a resolution. */
		STANDARD,
		/** To Do and In Progress only. */
		NO_DONE,
		/** As {@link #STANDARD}, but Done requires also {@link JiraTestServer#SCREEN_FIELD}. */
		SCREEN;
	}

	private record Transition(String id, String name, Status to, List<String> required) {
		// Pure data.
	}

	private record Project(String id, String key, String name, Workflow workflow, int[] next) {
		// Pure data.
	}

	private record Account(String name, String display, String email, String token, boolean write) {
		// Pure data.
	}

	/**
	 * A file attached to an issue.
	 */
	public record Attachment(String name, String contentType, String content) {
		// Pure data.
	}

	private static final class Comment {
		final String _id;

		final Account _author;

		final JsonNode _body;

		final Instant _created;

		Comment(String id, Account author, JsonNode body, Instant created) {
			_id = id;
			_author = author;
			_body = body;
			_created = created;
		}
	}

	private static final class Issue {
		final String _id;

		String _key;

		Project _project;

		String _summary;

		JsonNode _description;

		List<String> _labels;

		Status _status = Status.TODO;

		final Account _reporter;

		final Instant _created;

		Instant _updated;

		final List<Comment> _comments = new ArrayList<>();

		final List<Attachment> _attachments = new ArrayList<>();

		Issue(String id, String key, Project project, Account reporter, Instant created) {
			_id = id;
			_key = key;
			_project = project;
			_reporter = reporter;
			_created = created;
			_updated = created;
		}
	}

	private final JiraEdition _edition;

	private final JiraExamples _examples;

	private final HttpServer _server;

	private final ObjectMapper _json = new ObjectMapper();

	private final Map<String, Project> _projects = new LinkedHashMap<>();

	private final Map<String, Issue> _issues = new LinkedHashMap<>();

	private final Map<String, String> _moved = new LinkedHashMap<>();

	private final List<Account> _accounts = List.of(new Account(USER, USER_DISPLAY, USER_EMAIL, TOKEN, true),
		new Account(VIEWER, "Viewer", VIEWER_EMAIL, VIEWER_TOKEN, false));

	private final List<String> _requests = new CopyOnWriteArrayList<>();

	private boolean _attachmentsEnabled = true;

	private boolean _captcha;

	private int _nextId = 10100;

	private Instant _now = Instant.parse("2026-11-24T10:00:00Z");

	/**
	 * Starts a fake Jira of the given edition with the projects {@link #PROJECT},
	 * {@link #OTHER_PROJECT}, {@link #NO_DONE_PROJECT} and {@link #SCREEN_PROJECT}.
	 */
	public JiraTestServer(JiraEdition edition) throws IOException {
		_edition = edition;
		_examples = JiraExamples.of(edition);
		addProject(PROJECT, Workflow.STANDARD);
		addProject(OTHER_PROJECT, Workflow.STANDARD);
		addProject(NO_DONE_PROJECT, Workflow.NO_DONE);
		addProject(SCREEN_PROJECT, Workflow.SCREEN);
		_server = HttpServer.create(new InetSocketAddress(LOOPBACK, 0), 0);
		_server.createContext("/", this::handle);
		_server.start();
	}

	/**
	 * The edition of the server.
	 */
	public JiraEdition edition() {
		return _edition;
	}

	/**
	 * The URL a tracker connection names: the site (Cloud) or the Jira with its context path (Data
	 * Center), ending with a slash.
	 */
	public String url() {
		String root = "http://" + LOOPBACK + ":" + _server.getAddress().getPort();
		return _edition == JiraEdition.CLOUD ? root + "/" : root + CONTEXT_PATH;
	}

	/**
	 * The requests the server answered, as {@code METHOD path}.
	 */
	public List<String> requests() {
		return _requests;
	}

	/**
	 * Adds a project with the given workflow.
	 */
	public synchronized void addProject(String key, Workflow workflow) {
		String id = String.valueOf(10000 + _projects.size());
		_projects.put(key, new Project(id, key, key.charAt(0) + key.substring(1).toLowerCase(), workflow, new int[] { 1 }));
	}

	/**
	 * Moves the issue of the given key to another project, as Jira's "Move" does: the old key
	 * answers the issue under its new key.
	 *
	 * @return The new key.
	 */
	public synchronized String move(String key, String project) {
		Issue issue = _issues.remove(key);
		Project target = _projects.get(project);
		String newKey = target.key() + "-" + target.next()[0]++;
		issue._key = newKey;
		issue._project = target;
		_issues.put(newKey, issue);
		_moved.put(key, newKey);
		return newKey;
	}

	/**
	 * Switches the attachments on or off.
	 */
	public synchronized void setAttachmentsEnabled(boolean enabled) {
		_attachmentsEnabled = enabled;
	}

	/**
	 * Whether every user has to solve a CAPTCHA, as after failed logins.
	 */
	public synchronized void setCaptcha(boolean captcha) {
		_captcha = captcha;
	}

	/**
	 * The files attached to the issue of the given key.
	 */
	public synchronized List<Attachment> attachments(String key) {
		return List.copyOf(_issues.get(key)._attachments);
	}

	@Override
	public void close() {
		_server.stop(0);
	}

	private void handle(HttpExchange exchange) throws IOException {
		try {
			synchronized (this) {
				dispatch(exchange);
			}
		} catch (RuntimeException ex) {
			send(exchange, 500, error("Internal error of the fake: " + ex));
		} finally {
			exchange.close();
		}
	}

	private void dispatch(HttpExchange exchange) throws IOException {
		String method = exchange.getRequestMethod();
		String path = exchange.getRequestURI().getRawPath();
		_requests.add(method + " " + path);
		String api;
		if (_edition == JiraEdition.CLOUD) {
			if (path.equals(CLOUD_API_2 + "serverInfo")) {
				send(exchange, 200, cloudServerInfo());
				return;
			}
			if (path.startsWith(CLOUD_API_2)) {
				// A site of Jira Cloud refuses a personal access token.
				sendText(exchange, 401, "Client must be authenticated to access this resource.");
				return;
			}
			if (!path.startsWith(CLOUD_API)) {
				sendText(exchange, 404, "<html><body>Not found</body></html>");
				return;
			}
			api = path.substring(CLOUD_API.length());
		} else {
			String base = CONTEXT_PATH + DATACENTER_API;
			if (!path.startsWith(base)) {
				sendText(exchange, 404, "<html><body>Oops, you've found a dead link.</body></html>");
				return;
			}
			api = path.substring(base.length());
			if (api.equals("serverInfo")) {
				send(exchange, 200, dataCenterServerInfo());
				return;
			}
		}
		Account account = authenticate(exchange);
		if (account == null) {
			if (_edition == JiraEdition.CLOUD) {
				sendText(exchange, 401, "Client must be authenticated to access this resource.");
			} else {
				exchange.getResponseHeaders().add("X-Seraph-LoginReason", "AUTHENTICATED_FAILED");
				send(exchange, 401,
					error("You are not authenticated. Authentication required to perform this operation."));
			}
			return;
		}
		if (_captcha) {
			exchange.getResponseHeaders().add("X-Seraph-LoginReason", "AUTHENTICATION_DENIED");
			sendText(exchange, 403, "<html><body>CAPTCHA required</body></html>");
			return;
		}
		Map<String, List<String>> query = query(exchange);
		if (api.equals("attachment/meta") && method.equals("GET")) {
			ObjectNode answer = (ObjectNode) template("get", "attachment/meta", 200);
			answer.put("enabled", _attachmentsEnabled);
			answer.put("uploadLimit", MAX_ATTACHMENT);
			send(exchange, 200, answer);
			return;
		}
		if (api.equals("myself") && method.equals("GET")) {
			send(exchange, 200, user(account));
			return;
		}
		if (_edition == JiraEdition.CLOUD && api.equals("project/search") && method.equals("GET")) {
			send(exchange, 200, projectPage(query));
			return;
		}
		if (_edition == JiraEdition.DATA_CENTER && api.equals("project") && method.equals("GET")) {
			ArrayNode result = JsonNodeFactory.instance.arrayNode();
			for (Project project : _projects.values()) {
				result.add(projectSummary(project, template("get", "project", 200).get(0)));
			}
			send(exchange, 200, result);
			return;
		}
		Matcher projectPath = PROJECT_PATH.matcher(api);
		if (projectPath.matches() && method.equals("GET")) {
			Project project = _projects.get(decode(projectPath.group(1)));
			if (project == null) {
				send(exchange, 404, error("No project could be found with key '" + decode(projectPath.group(1)) + "'."));
				return;
			}
			send(exchange, 200, project(project));
			return;
		}
		if ((api.equals("search/jql") && _edition == JiraEdition.CLOUD
			|| api.equals("search") && _edition == JiraEdition.DATA_CENTER) && method.equals("POST")) {
			search(exchange, body(exchange));
			return;
		}
		if (api.equals("issue") && method.equals("POST")) {
			create(exchange, account, body(exchange));
			return;
		}
		Matcher issuePath = ISSUE_PATH.matcher(api);
		if (issuePath.matches()) {
			String key = decode(issuePath.group(1));
			Issue issue = issue(key);
			if (issue == null) {
				send(exchange, 404, error("Issue does not exist or you do not have permission to see it."));
				return;
			}
			String part = issuePath.group(2);
			if (part == null && method.equals("GET")) {
				if (_edition == JiraEdition.DATA_CENTER && query.getOrDefault("fields", List.of()).size() > 1) {
					send(exchange, 400, error("More than one value of the parameter 'fields'."));
					return;
				}
				send(exchange, 200, issueAnswer(issue, fields(query), template("get", "issue/{issueIdOrKey}", 200)));
				return;
			}
			if (part == null && method.equals("PUT")) {
				edit(exchange, account, issue, body(exchange));
				return;
			}
			if ("/attachments".equals(part) && method.equals("POST")) {
				attach(exchange, account, issue);
				return;
			}
			if ("/comment".equals(part) && method.equals("GET")) {
				comments(exchange, issue, query);
				return;
			}
			if ("/comment".equals(part) && method.equals("POST")) {
				comment(exchange, account, issue, body(exchange));
				return;
			}
			if ("/transitions".equals(part) && method.equals("GET")) {
				boolean withFields = query.getOrDefault("expand", List.of()).stream()
					.anyMatch(value -> value.contains(TRANSITION_FIELDS));
				send(exchange, 200, transitions(issue, withFields));
				return;
			}
			if ("/transitions".equals(part) && method.equals("POST")) {
				transition(exchange, account, issue, body(exchange));
				return;
			}
		}
		send(exchange, 404, error("Null resource " + method + " " + api));
	}

	private Issue issue(String key) {
		Issue issue = _issues.get(key);
		if (issue == null && _moved.containsKey(key)) {
			issue = _issues.get(_moved.get(key));
		}
		return issue;
	}

	private Account authenticate(HttpExchange exchange) {
		String auth = exchange.getRequestHeaders().getFirst("Authorization");
		if (auth == null) {
			return null;
		}
		for (Account account : _accounts) {
			if (_edition == JiraEdition.CLOUD) {
				String basic = "Basic " + Base64.getEncoder()
					.encodeToString((account.email() + ":" + account.token()).getBytes(StandardCharsets.UTF_8));
				if (basic.equals(auth)) {
					return account;
				}
			} else if (("Bearer " + account.token()).equals(auth)) {
				return account;
			}
		}
		return null;
	}

	private void search(HttpExchange exchange, JsonNode request) throws IOException {
		if (isUnknownMember(exchange, request, SEARCH_MEMBERS)) {
			return;
		}
		String jql = request.path("jql").asText();
		Matcher matcher = JQL.matcher(jql);
		if (!matcher.matches()) {
			send(exchange, 400, error("Error in the JQL Query: " + jql));
			return;
		}
		String key = unquote(matcher.group(1));
		if (!_projects.containsKey(key)) {
			send(exchange, 400, error("The value '" + key + "' does not exist for the field 'project'."));
			return;
		}
		String category = matcher.group(2);
		List<String> labels = new ArrayList<>();
		Matcher label = JQL_LABEL.matcher(matcher.group(3));
		while (label.find()) {
			labels.add(unquote(label.group(1)));
		}
		String text = matcher.group(4);
		if (text != null && !(SEARCH_WORDS.matcher(text).matches() && text.equals(matcher.group(5)))) {
			send(exchange, 400, error("Unable to parse the text '" + text + "' for field 'summary'."));
			return;
		}
		List<Issue> found = new ArrayList<>();
		for (Issue issue : _issues.values()) {
			if (!issue._project.key().equals(key) || !issue._labels.containsAll(labels)) {
				continue;
			}
			boolean done = issue._status == Status.DONE;
			if ("=".equals(category) && !done || "!=".equals(category) && done) {
				continue;
			}
			if (text != null && !(containsWords(issue._summary, text)
				|| issue._description != null && containsWords(issue._description.toString(), text))) {
				continue;
			}
			found.add(issue);
		}
		found.sort((a, b) -> Integer.compare(number(b._key), number(a._key)));
		List<String> fields = new ArrayList<>();
		request.path("fields").forEach(field -> fields.add(field.asText()));
		int limit = Math.min(MAX_PAGE, request.path("maxResults").asInt(50));
		int start;
		if (_edition == JiraEdition.CLOUD) {
			String token = request.path("nextPageToken").asText("");
			start = token.isEmpty() ? 0 : Integer.parseInt(token.substring("page-".length()));
		} else {
			start = request.path("startAt").asInt(0);
		}
		String operation = _edition == JiraEdition.CLOUD ? "search/jql" : "search";
		ObjectNode answer = (ObjectNode) template("post", operation, 200);
		JsonNode issueTemplate = answer.path("issues").path(0);
		ArrayNode issues = answer.putArray("issues");
		for (int n = start; n < Math.min(found.size(), start + limit); n++) {
			issues.add(issueAnswer(found.get(n), fields, issueTemplate.deepCopy()));
		}
		boolean last = start + limit >= found.size();
		if (_edition == JiraEdition.CLOUD) {
			answer.put("isLast", last);
			if (last) {
				answer.remove("nextPageToken");
			} else {
				answer.put("nextPageToken", "page-" + (start + limit));
			}
		} else {
			answer.put("startAt", start);
			answer.put("maxResults", limit);
			answer.put("total", found.size());
		}
		send(exchange, 200, answer);
	}

	private static boolean containsWords(String text, String words) {
		Set<String> index = Set.of(Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}'.,;_]+"))
			.distinct().toArray(String[]::new));
		return index.containsAll(List.of(words.split(" +")));
	}

	/**
	 * Refuses a request with a member Jira Data Center does not know.
	 */
	private boolean isUnknownMember(HttpExchange exchange, JsonNode request, Set<String> known) throws IOException {
		if (_edition == JiraEdition.DATA_CENTER) {
			for (Map.Entry<String, JsonNode> member : request.properties()) {
				if (!known.contains(member.getKey())) {
					send(exchange, 400, error("Unrecognized field \"" + member.getKey() + "\""));
					return true;
				}
			}
		}
		return false;
	}

	private void attach(HttpExchange exchange, Account account, Issue issue) throws IOException {
		if (!"no-check".equals(exchange.getRequestHeaders().getFirst(TOKEN_HEADER))) {
			sendText(exchange, 403, "XSRF check failed");
			return;
		}
		if (!_attachmentsEnabled || !account.write()) {
			send(exchange, 403, error("You do not have permission to create attachments for this issue."));
			return;
		}
		String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		Matcher type = MULTIPART.matcher(exchange.getRequestHeaders().getFirst("Content-Type"));
		if (!type.matches()) {
			send(exchange, 415, null);
			return;
		}
		String part = body.substring(body.indexOf("\r\n") + 2, body.lastIndexOf("\r\n--" + type.group(1) + "--"));
		int end = part.indexOf("\r\n\r\n");
		Matcher headers = FILE_PART.matcher(part.substring(0, end));
		if (!headers.matches()) {
			send(exchange, 400, error("No file in the form field 'file'."));
			return;
		}
		String content = part.substring(end + 4);
		if (content.length() > MAX_ATTACHMENT) {
			send(exchange, 413, error("The file is larger than " + MAX_ATTACHMENT + " bytes."));
			return;
		}
		Attachment attachment = new Attachment(headers.group(1), headers.group(2), content);
		issue._attachments.add(attachment);
		ArrayNode answer = (ArrayNode) template("post", "issue/{issueIdOrKey}/attachments", 200);
		while (answer.size() > 1) {
			answer.remove(1);
		}
		ObjectNode entry = (ObjectNode) answer.get(0);
		String id = String.valueOf(_nextId++);
		entry.put("id", id);
		entry.put("filename", attachment.name());
		entry.put("mimeType", attachment.contentType());
		entry.put("size", content.length());
		entry.put("created", TIME.format(tick()));
		entry.put("content", url() + "secure/attachment/" + id);
		entry.set("author", user(account));
		send(exchange, 200, answer);
	}

	private void create(HttpExchange exchange, Account account, JsonNode request) throws IOException {
		if (isUnknownMember(exchange, request, ISSUE_MEMBERS)) {
			return;
		}
		JsonNode fields = request.path("fields");
		Project project = _projects.get(fields.path("project").path("key").asText());
		if (project == null) {
			send(exchange, 400, fieldError("project", "valid project is required"));
			return;
		}
		if (!account.write()) {
			send(exchange, 403, error("You do not have permission to create issues in this project."));
			return;
		}
		String type = fields.path("issuetype").path("id").asText();
		if (!List.of("3", "1").contains(type)) {
			send(exchange, 400, fieldError("issuetype", "valid issue type is required"));
			return;
		}
		String summary = fields.path("summary").asText("");
		if (summary.isBlank()) {
			send(exchange, 400, fieldError("summary", "You must specify a summary of the issue."));
			return;
		}
		String refusal = checkText(fields.get("description"));
		if (refusal != null) {
			send(exchange, 400, fieldError("description", refusal));
			return;
		}
		List<String> labels = new ArrayList<>();
		fields.path("labels").forEach(label -> labels.add(label.asText()));
		for (String label : labels) {
			if (label.chars().anyMatch(Character::isWhitespace)) {
				send(exchange, 400, fieldError("labels", "The label '" + label + "' contains spaces which is invalid."));
				return;
			}
		}
		String id = String.valueOf(_nextId++);
		String key = project.key() + "-" + project.next()[0]++;
		Issue issue = new Issue(id, key, project, account, tick());
		issue._summary = summary;
		issue._description = nullIfMissing(fields.get("description"));
		issue._labels = labels;
		_issues.put(key, issue);
		ObjectNode answer = (ObjectNode) template("post", "issue", 201);
		answer.put("id", id);
		answer.put("key", key);
		answer.put("self", apiUrl() + "issue/" + id);
		send(exchange, 201, answer);
	}

	private void edit(HttpExchange exchange, Account account, Issue issue, JsonNode request) throws IOException {
		if (isUnknownMember(exchange, request, ISSUE_MEMBERS)) {
			return;
		}
		if (!account.write()) {
			send(exchange, 403, error("You do not have permission to edit issues in this project."));
			return;
		}
		JsonNode fields = request.path("fields");
		if (fields.has("description")) {
			String refusal = checkText(fields.get("description"));
			if (refusal != null) {
				send(exchange, 400, fieldError("description", refusal));
				return;
			}
		}
		if (fields.has("labels")) {
			List<String> labels = new ArrayList<>();
			fields.path("labels").forEach(label -> labels.add(label.asText()));
			for (String label : labels) {
				if (label.chars().anyMatch(Character::isWhitespace)) {
					send(exchange, 400, fieldError("labels", "The label '" + label + "' contains spaces which is invalid."));
					return;
				}
			}
			issue._labels = labels;
		}
		if (fields.has("summary")) {
			issue._summary = fields.get("summary").asText();
		}
		if (fields.has("description")) {
			issue._description = nullIfMissing(fields.get("description"));
		}
		issue._updated = tick();
		send(exchange, 204, null);
	}

	private void comments(HttpExchange exchange, Issue issue, Map<String, List<String>> query) throws IOException {
		int start = Integer.parseInt(first(query, "startAt", "0"));
		int limit = Integer.parseInt(first(query, "maxResults", "50"));
		ObjectNode answer = (ObjectNode) template("get", "issue/{issueIdOrKey}/comment", 200);
		JsonNode commentTemplate = answer.path("comments").path(0);
		ArrayNode comments = answer.putArray("comments");
		for (int n = start; n < Math.min(issue._comments.size(), start + limit); n++) {
			comments.add(commentAnswer(issue, issue._comments.get(n), commentTemplate.deepCopy()));
		}
		answer.put("startAt", start);
		answer.put("maxResults", limit);
		answer.put("total", issue._comments.size());
		send(exchange, 200, answer);
	}

	private void comment(HttpExchange exchange, Account account, Issue issue, JsonNode request) throws IOException {
		if (!account.write()) {
			send(exchange, 403, error("You do not have the permission to comment on this issue."));
			return;
		}
		JsonNode body = request.get("body");
		String refusal = checkText(body);
		if (body == null || body.isNull() || refusal != null) {
			send(exchange, 400, fieldError("comment", refusal == null ? "Comment body can not be empty!" : refusal));
			return;
		}
		Comment comment = new Comment(String.valueOf(_nextId++), account, body, tick());
		issue._comments.add(comment);
		issue._updated = comment._created;
		send(exchange, 201, commentAnswer(issue, comment, template("post", "issue/{issueIdOrKey}/comment", 201)));
	}

	private void transition(HttpExchange exchange, Account account, Issue issue, JsonNode request) throws IOException {
		if (!account.write()) {
			send(exchange, 403, error("You do not have permission to transition this issue."));
			return;
		}
		String id = request.path("transition").path("id").asText();
		for (Transition transition : transitions(issue)) {
			if (!transition.id().equals(id)) {
				continue;
			}
			for (String field : transition.required()) {
				if (!request.path("fields").has(field)) {
					send(exchange, 400, fieldError(field, "Field " + field + " is required."));
					return;
				}
			}
			issue._status = transition.to();
			issue._updated = tick();
			send(exchange, 204, null);
			return;
		}
		send(exchange, 400, error("Transition id '" + id + "' is not valid for this issue."));
	}

	private List<Transition> transitions(Issue issue) {
		List<Transition> result = new ArrayList<>();
		Workflow workflow = issue._project.workflow();
		if (issue._status != Status.TODO) {
			result.add(new Transition("11", "Back to To Do", Status.TODO, List.of()));
		}
		if (issue._status != Status.IN_PROGRESS) {
			result.add(new Transition("21", "Start Progress", Status.IN_PROGRESS, List.of()));
		}
		if (issue._status != Status.DONE && workflow != Workflow.NO_DONE) {
			result.add(new Transition("31", "Resolve", Status.DONE,
				workflow == Workflow.SCREEN ? List.of(RESOLUTION, SCREEN_FIELD) : List.of(RESOLUTION)));
		}
		return result;
	}

	private JsonNode transitions(Issue issue, boolean withFields) {
		ObjectNode answer = (ObjectNode) template("get", "issue/{issueIdOrKey}/transitions", 200);
		JsonNode transitionTemplate = answer.path("transitions").path(0);
		ArrayNode list = answer.putArray("transitions");
		for (Transition transition : transitions(issue)) {
			ObjectNode entry = transitionTemplate.deepCopy();
			entry.put("id", transition.id());
			entry.put("name", transition.name());
			entry.set("to", status(transition.to()));
			ObjectNode fields = entry.putObject("fields");
			if (withFields) {
				for (String field : transition.required()) {
					ObjectNode meta = fields.putObject(field);
					meta.put("required", true);
					meta.put("hasDefaultValue", false);
					meta.put("name", field);
					ArrayNode allowed = meta.putArray("allowedValues");
					if (field.equals(RESOLUTION)) {
						allowed.addObject().put("id", "10000").put("name", "Done").put("self", apiUrl() + "resolution/10000");
						allowed.addObject().put("id", "10001").put("name", "Won't Do").put("self", apiUrl() + "resolution/10001");
					}
				}
			} else {
				entry.remove("fields");
			}
			list.add(entry);
		}
		return answer;
	}

	private JsonNode issueAnswer(Issue issue, List<String> fields, JsonNode template) {
		ObjectNode answer = (ObjectNode) template;
		answer.put("id", issue._id);
		answer.put("key", issue._key);
		answer.put("self", apiUrl() + "issue/" + issue._id);
		ObjectNode result = JsonNodeFactory.instance.objectNode();
		for (String field : fields) {
			switch (field) {
				case "summary":
					result.put(field, issue._summary);
					break;
				case "description":
					result.set(field, issue._description == null ? JsonNodeFactory.instance.nullNode() : issue._description);
					break;
				case "labels": {
					ArrayNode labels = result.putArray(field);
					issue._labels.forEach(labels::add);
					break;
				}
				case "status":
					result.set(field, status(issue._status));
					break;
				case "reporter":
					result.set(field, user(issue._reporter));
					break;
				case "created":
					result.put(field, TIME.format(issue._created));
					break;
				case "updated":
					result.put(field, TIME.format(issue._updated));
					break;
				case "project":
					result.set(field, projectSummary(issue._project, projectTemplate()));
					break;
				default:
					break;
			}
		}
		answer.set("fields", result);
		return answer;
	}

	private JsonNode commentAnswer(Issue issue, Comment comment, JsonNode template) {
		ObjectNode answer = (ObjectNode) template;
		answer.put("id", comment._id);
		answer.set("author", user(comment._author));
		answer.set("updateAuthor", user(comment._author));
		answer.set("body", comment._body);
		answer.put("created", TIME.format(comment._created));
		answer.put("updated", TIME.format(comment._created));
		answer.put("self", apiUrl() + "issue/" + issue._id + "/comment/" + comment._id);
		answer.remove("visibility");
		return answer;
	}

	private JsonNode user(Account account) {
		ObjectNode answer = (ObjectNode) template("get", "myself", 200);
		answer.put("displayName", account.display());
		answer.put("emailAddress", account.email());
		answer.put("active", true);
		if (_edition == JiraEdition.CLOUD) {
			answer.put("accountType", OTHER_KIND);
			answer.put("accountId", "5b10a2844c20165700ede" + account.name());
			answer.put("self", apiUrl() + "user?accountId=5b10a2844c20165700ede" + account.name());
		} else {
			answer.remove(List.of("accountId", "accountType"));
			answer.put("name", account.name());
			answer.put("key", "JIRAUSER" + account.name());
			answer.put("self", apiUrl() + "user?username=" + account.name());
		}
		return answer;
	}

	private JsonNode status(Status status) {
		ObjectNode result = (ObjectNode) template("get", "issue/{issueIdOrKey}/transitions", 200).path("transitions")
			.path(0).path("to").deepCopy();
		result.put("id", status._id);
		result.put("name", status._name);
		result.put("self", apiUrl() + "status/" + status._id);
		ObjectNode category = result.putObject("statusCategory");
		category.put("id", status._categoryId);
		category.put("key", status._category);
		category.put("name", status._name);
		category.put("colorName", status._color);
		category.put("self", apiUrl() + "statuscategory/" + status._categoryId);
		return result;
	}

	private JsonNode projectTemplate() {
		return _edition == JiraEdition.CLOUD ? template("get", "project/search", 200).path("values").path(0)
			: template("get", "project", 200).path(0);
	}

	private JsonNode projectSummary(Project project, JsonNode template) {
		ObjectNode result = (ObjectNode) template.deepCopy();
		result.put("id", project.id());
		result.put("key", project.key());
		result.put("name", project.name());
		result.put("self", apiUrl() + "project/" + project.id());
		result.put("projectTypeKey", OTHER_KIND);
		result.remove("issueTypes");
		return result;
	}

	private JsonNode project(Project project) {
		ObjectNode result = (ObjectNode) template("get", "project/{projectIdOrKey}", 200);
		result.put("id", project.id());
		result.put("key", project.key());
		result.put("name", project.name());
		result.put("self", apiUrl() + "project/" + project.id());
		ArrayNode types = result.putArray("issueTypes");
		types.addObject().put("id", "3").put("name", "Task").put("subtask", false).put("description",
			"A task that needs to be done.");
		types.addObject().put("id", "1").put("name", "Bug").put("subtask", false).put("description",
			"A problem with the software.");
		types.addObject().put("id", "5").put("name", "Sub-task").put("subtask", true).put("description",
			"A part of a task.");
		if (_edition == JiraEdition.CLOUD) {
			for (JsonNode type : types) {
				((ObjectNode) type).put("hierarchyLevel", type.path("subtask").asBoolean() ? -1 : 0);
			}
		}
		return result;
	}

	private JsonNode projectPage(Map<String, List<String>> query) {
		int start = Integer.parseInt(first(query, "startAt", "0"));
		int limit = Integer.parseInt(first(query, "maxResults", "50"));
		ObjectNode answer = (ObjectNode) template("get", "project/search", 200);
		JsonNode projectTemplate = answer.path("values").path(0);
		ArrayNode values = answer.putArray("values");
		List<Project> all = new ArrayList<>(_projects.values());
		for (int n = start; n < Math.min(all.size(), start + limit); n++) {
			values.add(projectSummary(all.get(n), projectTemplate));
		}
		answer.put("startAt", start);
		answer.put("maxResults", limit);
		answer.put("total", all.size());
		answer.put("isLast", start + limit >= all.size());
		answer.put("self", apiUrl() + "project/search?startAt=" + start + "&maxResults=" + limit);
		answer.remove("nextPage");
		return answer;
	}

	/**
	 * The server information of a Data Center, written by hand after the documentation of
	 * {@code GET /rest/api/2/serverInfo}.
	 */
	private JsonNode dataCenterServerInfo() {
		ObjectNode result = JsonNodeFactory.instance.objectNode();
		result.put("baseUrl", url().substring(0, url().length() - 1));
		result.put("version", "11.3.14");
		result.putArray("versionNumbers").add(11).add(3).add(14);
		result.put("deploymentType", "DataCenter");
		result.put("buildNumber", 11030014);
		result.put("serverTitle", "Jira");
		return result;
	}

	/**
	 * The server information of a site of Jira Cloud, written by hand after the example of
	 * {@code GET /rest/api/3/serverInfo} of the description of the Jira Cloud platform REST API.
	 */
	private JsonNode cloudServerInfo() {
		ObjectNode result = JsonNodeFactory.instance.objectNode();
		result.put("baseUrl", url().substring(0, url().length() - 1));
		result.put("version", "1001.0.0-SNAPSHOT");
		result.putArray("versionNumbers").add(1001).add(0).add(0);
		result.put("deploymentType", "Cloud");
		result.put("buildNumber", 100224);
		result.put("serverTitle", "Jira");
		return result;
	}

	/**
	 * Refuses a description or comment in the format of the other edition.
	 *
	 * @return The refusal, {@code null} if the format is the one of the edition.
	 */
	private String checkText(JsonNode text) {
		if (text == null || text.isNull()) {
			return null;
		}
		if (_edition == JiraEdition.CLOUD && !(text.isObject() && "doc".equals(text.path("type").asText()))) {
			return "Operation value must be an Atlassian Document (see the Atlassian Document Format)";
		}
		if (_edition == JiraEdition.DATA_CENTER && !text.isTextual()) {
			return "Operation value must be a string";
		}
		return null;
	}

	private JsonNode template(String method, String path, int status) {
		String full = _edition == JiraEdition.CLOUD ? "/rest/api/3/" + path : "/rest/api/2/" + path;
		return _examples.answer(method, full, status);
	}

	private String apiUrl() {
		return _edition == JiraEdition.CLOUD ? url() + "rest/api/3/" : url() + DATACENTER_API;
	}

	private Instant tick() {
		_now = _now.plusSeconds(60);
		return _now;
	}

	private static int number(String key) {
		return Integer.parseInt(key.substring(key.lastIndexOf('-') + 1));
	}

	private static JsonNode nullIfMissing(JsonNode value) {
		return value == null || value.isNull() ? null : value;
	}

	private static String unquote(String value) {
		return value.replace("\\\"", "\"").replace("\\\\", "\\");
	}

	private static List<String> fields(Map<String, List<String>> query) {
		List<String> result = new ArrayList<>();
		for (String value : query.getOrDefault("fields", List.of())) {
			for (String field : value.split(",")) {
				if (!field.isBlank()) {
					result.add(field.strip());
				}
			}
		}
		return result;
	}

	private static String first(Map<String, List<String>> query, String name, String fallback) {
		List<String> values = query.get(name);
		return values == null || values.isEmpty() ? fallback : values.get(0);
	}

	private static Map<String, List<String>> query(HttpExchange exchange) {
		Map<String, List<String>> result = new LinkedHashMap<>();
		String raw = exchange.getRequestURI().getRawQuery();
		if (raw == null) {
			return result;
		}
		for (String pair : raw.split("&")) {
			int eq = pair.indexOf('=');
			String name = decode(eq < 0 ? pair : pair.substring(0, eq));
			String value = eq < 0 ? "" : decode(pair.substring(eq + 1));
			result.computeIfAbsent(name, x -> new ArrayList<>()).add(value);
		}
		return result;
	}

	private static String decode(String value) {
		return URLDecoder.decode(value, StandardCharsets.UTF_8);
	}

	private JsonNode body(HttpExchange exchange) throws IOException {
		byte[] bytes = exchange.getRequestBody().readAllBytes();
		return bytes.length == 0 ? JsonNodeFactory.instance.objectNode() : _json.readTree(bytes);
	}

	private static JsonNode error(String message) {
		ObjectNode result = JsonNodeFactory.instance.objectNode();
		result.putArray("errorMessages").add(message);
		result.putObject("errors");
		return result;
	}

	private static JsonNode fieldError(String field, String message) {
		ObjectNode result = JsonNodeFactory.instance.objectNode();
		result.putArray("errorMessages");
		result.putObject("errors").put(field, message);
		return result;
	}

	private void send(HttpExchange exchange, int status, JsonNode body) throws IOException {
		if (body == null) {
			exchange.sendResponseHeaders(status, -1);
			return;
		}
		byte[] bytes = _json.writeValueAsBytes(body);
		exchange.getResponseHeaders().set("Content-Type", JSON_TYPE);
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

	private static void sendText(HttpExchange exchange, int status, String text) throws IOException {
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "text/html;charset=UTF-8");
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

}
