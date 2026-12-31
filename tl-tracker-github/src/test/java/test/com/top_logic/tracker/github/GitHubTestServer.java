/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.github;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import com.top_logic.basic.credential.CredentialProvider;

/**
 * A fake of a GitHub Enterprise Server for the tests: the issues of repositories, with the answers
 * the documentation of the REST API of GitHub names for tokens, scopes, permissions and missing
 * repositories.
 */
final class GitHubTestServer implements AutoCloseable {

	/**
	 * The permission of a fine-grained token on issues.
	 */
	static final String ISSUES = "issues=write";

	/**
	 * The scope of a classic token for private repositories.
	 */
	static final String SCOPE_REPO = "repo";

	/** The number of hits of a search that can be read. */
	private static final int MAX_HITS = 1000;

	private static final String LOOPBACK = "127.0.0.1";

	private static final String API = "/api/v3";

	private static final Pattern REPO_PATH = Pattern.compile("/repos/([^/?]+)/([^/?]+)(/.*)?");

	private static final Pattern PHRASE = Pattern.compile("\"([^\"]*)\"");

	private final ObjectMapper _json = new ObjectMapper();

	private final HttpServer _server;

	private final Map<String, Token> _tokens = new HashMap<>();

	private final Map<String, Repo> _repositories = new LinkedHashMap<>();

	private final AtomicInteger _ids = new AtomicInteger();

	private final List<Recorded> _requests = Collections.synchronizedList(new ArrayList<>());

	private boolean _rateLimited;

	private static final class Repo {

		final String _owner;

		final String _name;

		final Set<String> _members;

		boolean _issuesEnabled = true;

		final Map<String, ObjectNode> _labels = new LinkedHashMap<>();

		final List<ObjectNode> _issues = new ArrayList<>();

		final Map<Integer, List<ObjectNode>> _comments = new HashMap<>();

		Repo(String owner, String name, Set<String> members) {
			_owner = owner;
			_name = name;
			_members = members;
		}
	}

	/**
	 * An access token.
	 *
	 * @param login
	 *        The user of the token.
	 * @param scopes
	 *        The scopes of a classic token, {@code null} for a fine-grained token.
	 * @param permissions
	 *        The permissions of a fine-grained token.
	 */
	private record Token(String login, Set<String> scopes, Set<String> permissions) {
		// Plain data.
	}

	/**
	 * A request the server received.
	 */
	record Recorded(String method, String path, String apiVersion, String body) {
		// Plain data.
	}

	/**
	 * Starts the server.
	 */
	GitHubTestServer() throws IOException {
		_server = HttpServer.create(new InetSocketAddress(LOOPBACK, 0), 0);
		_server.createContext("/", this::handle);
		_server.start();
	}

	/**
	 * The URL of the server, the URL of a connection to it, with a slash at its end.
	 */
	String url() {
		return "http://" + LOOPBACK + ":" + _server.getAddress().getPort() + "/";
	}

	/**
	 * Adds a classic access token with the given scopes.
	 */
	synchronized void addClassicToken(String token, String login, String... scopes) {
		_tokens.put(token, new Token(login, Set.of(scopes), Set.of()));
	}

	/**
	 * Adds a fine-grained access token with the given permissions.
	 */
	synchronized void addFineGrainedToken(String token, String login, String... permissions) {
		_tokens.put(token, new Token(login, null, Set.of(permissions)));
	}

	/**
	 * Adds a private repository the given users can see.
	 */
	synchronized void addRepository(String owner, String name, String... members) {
		_repositories.put(key(owner, name), new Repo(owner, name, Set.of(members)));
	}

	/**
	 * Whether the server refuses every request for its rate limit.
	 */
	synchronized void setRateLimited(boolean rateLimited) {
		_rateLimited = rateLimited;
	}

	/**
	 * Files an issue, or a pull request, in the given repository as the given user.
	 *
	 * @return The number of the issue.
	 */
	synchronized int addIssue(String owner, String name, String author, String title, boolean pullRequest,
			String... labels) {
		Repo repo = _repositories.get(key(owner, name));
		ObjectNode issue = newIssue(repo, author, title, "", List.of(labels));
		if (pullRequest) {
			issue.putObject("pull_request").put("url", url() + "api/v3/repos/" + owner + "/" + name + "/pulls/"
				+ issue.path("number").asInt());
		}
		return issue.path("number").asInt();
	}

	/**
	 * Comments on an issue of the given repository as the given user.
	 */
	synchronized void addComment(String owner, String name, int number, String author, String body) {
		Repo repo = _repositories.get(key(owner, name));
		repo._comments.computeIfAbsent(Integer.valueOf(number), n -> new ArrayList<>()).add(newComment(author, body));
	}

	/**
	 * The issue of the given number as stored, {@code null} if there is none.
	 */
	synchronized JsonNode issue(String owner, String name, int number) {
		for (ObjectNode issue : _repositories.get(key(owner, name))._issues) {
			if (issue.path("number").asInt() == number) {
				return issue.deepCopy();
			}
		}
		return null;
	}

	/**
	 * The names of the labels of the given repository.
	 */
	synchronized List<String> labels(String owner, String name) {
		return new ArrayList<>(_repositories.get(key(owner, name))._labels.keySet());
	}

	/**
	 * Switches the issues of the given repository off or on.
	 */
	synchronized void setIssuesEnabled(String owner, String name, boolean enabled) {
		_repositories.get(key(owner, name))._issuesEnabled = enabled;
	}

	private ObjectNode newIssue(Repo repo, String author, String title, String body, List<String> labels) {
		int number = repo._issues.size() + 1;
		ObjectNode issue = _json.createObjectNode();
		issue.put("id", 5_000_000_000L + _ids.incrementAndGet());
		issue.put("number", number);
		issue.put("title", title);
		issue.put("body", body);
		issue.put("state", "open");
		issue.set("user", user(author));
		issue.set("labels", labelsJson(repo, labels));
		issue.put("created_at", String.format("2026-01-01T10:%02d:00Z", Integer.valueOf(number % 60)));
		issue.put("updated_at", String.format("2026-01-01T10:%02d:00Z", Integer.valueOf(number % 60)));
		issue.put("html_url", url() + repo._owner + "/" + repo._name + "/issues/" + number);
		repo._issues.add(issue);
		return issue;
	}

	/**
	 * The labels of the given names, created in the repository if missing, as GitHub does when it
	 * is told a label it does not have.
	 */
	private ArrayNode labelsJson(Repo repo, List<String> names) {
		ArrayNode result = _json.createArrayNode();
		for (String name : names) {
			result.add(repo._labels.computeIfAbsent(name, n -> label(n, "ededed", null)).deepCopy());
		}
		return result;
	}

	private ObjectNode label(String name, String color, String description) {
		ObjectNode label = _json.createObjectNode();
		label.put("id", _ids.incrementAndGet());
		label.put("node_id", "LA_" + name);
		label.put("url", url());
		label.put("name", name);
		label.put("color", color);
		if (description != null) {
			label.put("description", description);
		}
		label.put("default", false);
		return label;
	}

	private ObjectNode newComment(String author, String body) {
		ObjectNode comment = _json.createObjectNode();
		comment.put("id", 7_000_000_000L + _ids.incrementAndGet());
		comment.put("body", body);
		comment.set("user", user(author));
		comment.put("created_at", "2026-01-02T09:00:00Z");
		comment.put("updated_at", "2026-01-02T09:00:00Z");
		comment.put("html_url", url());
		return comment;
	}

	/**
	 * The requests received.
	 */
	List<Recorded> requests() {
		synchronized (_requests) {
			return new ArrayList<>(_requests);
		}
	}

	/**
	 * Forgets the requests received.
	 */
	void clearRequests() {
		_requests.clear();
	}

	@Override
	public void close() {
		_server.stop(0);
	}

	private static String key(String owner, String name) {
		return (owner + "/" + name).toLowerCase(Locale.ROOT);
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			String path = exchange.getRequestURI().getRawPath();
			_requests.add(new Recorded(exchange.getRequestMethod(), path,
				exchange.getRequestHeaders().getFirst("X-GitHub-Api-Version"), body));
			synchronized (this) {
				if (path.startsWith(API + "/")) {
					api(exchange, path.substring(API.length()), body);
				} else {
					send(exchange, 404, error("Not Found"));
				}
			}
		}
	}

	private void api(HttpExchange exchange, String path, String body) throws IOException {
		Token token = token(exchange.getRequestHeaders().getFirst(CredentialProvider.AUTHORIZATION));
		if (token == null) {
			send(exchange, 401, error("Bad credentials"));
			return;
		}
		if (_rateLimited) {
			exchange.getResponseHeaders().add("X-RateLimit-Remaining", "0");
			send(exchange, 403, error("API rate limit exceeded"));
			return;
		}
		String method = exchange.getRequestMethod();
		Matcher repo = REPO_PATH.matcher(path);
		if (repo.matches()) {
			repository(exchange, token, method, repo.group(1), repo.group(2),
				repo.group(3) == null ? "" : repo.group(3), body);
		} else if ("GET".equals(method) && "/user/repos".equals(path)) {
			ArrayNode result = _json.createArrayNode();
			_repositories.values().stream().filter(r -> canRead(r, token)).forEach(r -> result.add(repositoryJson(r)));
			send(exchange, 200, page(exchange, result));
		} else if ("GET".equals(method) && "/search/issues".equals(path)) {
			search(exchange, token);
		} else {
			send(exchange, 404, error("Not Found"));
		}
	}

	/**
	 * Searches with quoted phrases and the qualifiers the tracker uses; anything else is refused, as
	 * GitHub would take it for another condition.
	 */
	private void search(HttpExchange exchange, Token token) throws IOException {
		String query = query("?" + exchange.getRequestURI().getRawQuery(), "q");
		List<String> phrases = PHRASE.matcher(query).results().map(match -> match.group(1)).toList();
		String state = null;
		Repo repo = null;
		for (String qualifier : PHRASE.matcher(query).replaceAll("").strip().split(" +")) {
			if (qualifier.startsWith("repo:")) {
				repo = _repositories.get(qualifier.substring("repo:".length()).toLowerCase(Locale.ROOT));
			} else if (qualifier.startsWith("state:")) {
				state = qualifier.substring("state:".length());
			} else if (!Set.of("is:issue", "in:title,body").contains(qualifier)) {
				throw new IllegalArgumentException("Unexpected in a query: " + qualifier);
			}
		}
		if (phrases.stream().mapToInt(String::length).sum() > 256) {
			send(exchange, 422, error("The search is longer than 256 characters."));
			return;
		}
		if (repo == null || !canRead(repo, token)) {
			ObjectNode answer = error("Validation Failed");
			answer.putArray("errors").addObject().put("message",
				"The listed users and repositories cannot be searched.");
			send(exchange, 422, answer);
			return;
		}
		ArrayNode hits = _json.createArrayNode();
		List<ObjectNode> issues = repo._issuesEnabled ? new ArrayList<>(repo._issues) : new ArrayList<>();
		Collections.reverse(issues);
		for (ObjectNode issue : issues) {
			String title = issue.path("title").asText().toLowerCase(Locale.ROOT);
			String text = issue.path("body").asText().toLowerCase(Locale.ROOT);
			if (!issue.has("pull_request") && (state == null || state.equals(issue.path("state").asText()))
				&& phrases.stream().map(phrase -> phrase.toLowerCase(Locale.ROOT))
					.allMatch(phrase -> title.contains(phrase) || text.contains(phrase))) {
				hits.add(issue.deepCopy().put("score", 1.0));
			}
		}
		if (Integer.parseInt(query("?" + exchange.getRequestURI().getRawQuery(), "page")) > MAX_HITS
			/ Integer.parseInt(query("?" + exchange.getRequestURI().getRawQuery(), "per_page"))) {
			send(exchange, 422, error("Only the first 1000 search results are available"));
			return;
		}
		ObjectNode answer = _json.createObjectNode();
		answer.put("total_count", hits.size()).put("incomplete_results", false).put("search_type", "lexical");
		answer.set("items", page(exchange, hits));
		send(exchange, 200, answer);
	}

	private void repository(HttpExchange exchange, Token token, String method, String owner, String name,
			String rest, String body) throws IOException {
		Repo repo = _repositories.get(key(owner, name));
		if (repo == null || !canRead(repo, token)) {
			send(exchange, 404, error("Not Found"));
		} else if (rest.isEmpty() && "GET".equals(method)) {
			send(exchange, 200, repositoryJson(repo));
		} else if (rest.equals("/labels") || rest.equals("/issues") || rest.startsWith("/issues/")) {
			if (repo._issuesEnabled) {
				issues(exchange, token, method, repo, rest, body);
			} else {
				send(exchange, 410, error("Issues are disabled for this repo"));
			}
		} else {
			send(exchange, 404, error("Not Found"));
		}
	}

	private static String query(String rest, String parameter) {
		int start = rest.indexOf('?');
		if (start < 0) {
			return null;
		}
		for (String pair : rest.substring(start + 1).split("&")) {
			if (pair.startsWith(parameter + "=")) {
				return URLDecoder.decode(pair.substring(parameter.length() + 1), StandardCharsets.UTF_8);
			}
		}
		return null;
	}

	/**
	 * Whether the token has the given permission; answers the refusal otherwise.
	 */
	private boolean allowed(HttpExchange exchange, Token token, String permission) throws IOException {
		if (token.scopes() != null) {
			if (token.scopes().contains(SCOPE_REPO)) {
				return true;
			}
			send(exchange, 404, error("Not Found"));
			return false;
		}
		if (token.permissions().contains(permission)) {
			return true;
		}
		send(exchange, 403, error("Resource not accessible by personal access token"));
		return false;
	}

	private void issues(HttpExchange exchange, Token token, String method, Repo repo, String rest, String body)
			throws IOException {
		String rawQuery = exchange.getRequestURI().getRawQuery();
		String query = rawQuery == null ? "" : "?" + rawQuery;
		if (rest.equals("/labels") && "GET".equals(method)) {
			ArrayNode all = _json.createArrayNode();
			repo._labels.values().forEach(label -> all.add(label.deepCopy()));
			send(exchange, 200, page(exchange, all));
		} else if (rest.equals("/labels") && "POST".equals(method)) {
			if (!allowed(exchange, token, ISSUES)) {
				return;
			}
			JsonNode request = _json.readTree(body);
			String name = request.path("name").asText();
			if (repo._labels.containsKey(name)) {
				ObjectNode answer = error("Validation Failed");
				ObjectNode detail = answer.putArray("errors").addObject();
				detail.put("resource", "Label");
				detail.put("code", "already_exists");
				detail.put("field", "name");
				send(exchange, 422, answer);
				return;
			}
			if (request.path("color").asText().startsWith("#")) {
				send(exchange, 422, error("Validation Failed: color is invalid"));
				return;
			}
			ObjectNode label = label(name, request.path("color").asText(), request.path("description").asText(null));
			repo._labels.put(name, label);
			send(exchange, 201, label);
		} else if (rest.equals("/issues") && "GET".equals(method)) {
			String state = query(query, "state");
			String labels = query(query, "labels");
			List<String> required = labels == null ? List.of() : List.of(labels.split(","));
			boolean newestFirst = "desc".equals(query(query, "direction")) || query(query, "direction") == null;
			ArrayNode all = _json.createArrayNode();
			List<ObjectNode> issues = new ArrayList<>(repo._issues);
			if (newestFirst) {
				Collections.reverse(issues);
			}
			for (ObjectNode issue : issues) {
				String issueState = issue.path("state").asText();
				if (state == null ? !"open".equals(issueState) : !"all".equals(state) && !state.equals(issueState)) {
					continue;
				}
				List<String> names = new ArrayList<>();
				issue.path("labels").forEach(label -> names.add(label.path("name").asText()));
				if (names.containsAll(required)) {
					ObjectNode copy = issue.deepCopy();
					copy.remove("body");
					all.add(copy);
				}
			}
			send(exchange, 200, page(exchange, all));
		} else if (rest.equals("/issues") && "POST".equals(method)) {
			if (!allowed(exchange, token, ISSUES)) {
				return;
			}
			JsonNode request = _json.readTree(body);
			if (!request.path("title").isTextual() || request.path("title").asText().isBlank()) {
				ObjectNode answer = error("Invalid request.\n\n\"title\" wasn't supplied.");
				send(exchange, 422, answer);
				return;
			}
			List<String> labels = new ArrayList<>();
			request.path("labels").forEach(label -> labels.add(label.asText()));
			ObjectNode issue = newIssue(repo, token.login(), request.path("title").asText(),
				request.path("body").asText(""), labels);
			send(exchange, 201, issue);
		} else {
			String[] parts = rest.substring("/issues/".length()).split("/");
			int number;
			try {
				number = Integer.parseInt(parts[0]);
			} catch (NumberFormatException ex) {
				send(exchange, 404, error("Not Found"));
				return;
			}
			ObjectNode issue = null;
			for (ObjectNode candidate : repo._issues) {
				if (candidate.path("number").asInt() == number) {
					issue = candidate;
				}
			}
			if (issue == null) {
				send(exchange, 404, error("Not Found"));
			} else if (parts.length == 1 && "GET".equals(method)) {
				send(exchange, 200, issue);
			} else if (parts.length == 1 && "PATCH".equals(method)) {
				if (!allowed(exchange, token, ISSUES)) {
					return;
				}
				JsonNode request = _json.readTree(body);
				if (request.has("assignees") || request.has("issue_field_values")) {
					send(exchange, 422, error("The fake GitHub expects no assignees and fields."));
					return;
				}
				if (request.has("title")) {
					issue.put("title", request.path("title").asText());
				}
				if (request.has("body")) {
					issue.put("body", request.path("body").asText());
				}
				if (request.has("state")) {
					issue.put("state", request.path("state").asText());
				}
				if (request.has("labels")) {
					List<String> labels = new ArrayList<>();
					request.path("labels").forEach(label -> labels.add(label.asText()));
					issue.set("labels", labelsJson(repo, labels));
				}
				issue.put("updated_at", "2026-01-03T09:00:00Z");
				send(exchange, 200, issue);
			} else if (parts.length == 2 && "comments".equals(parts[1]) && "GET".equals(method)) {
				ArrayNode all = _json.createArrayNode();
				repo._comments.getOrDefault(Integer.valueOf(number), List.of()).forEach(comment -> all.add(comment));
				send(exchange, 200, page(exchange, all));
			} else if (parts.length == 2 && "comments".equals(parts[1]) && "POST".equals(method)) {
				if (!allowed(exchange, token, ISSUES)) {
					return;
				}
				ObjectNode comment = newComment(token.login(), _json.readTree(body).path("body").asText());
				repo._comments.computeIfAbsent(Integer.valueOf(number), n -> new ArrayList<>()).add(comment);
				send(exchange, 201, comment);
			} else {
				send(exchange, 404, error("Not Found"));
			}
		}
	}

	private static boolean canRead(Repo repo, Token token) {
		return repo._owner.equals(token.login()) || repo._members.contains(token.login());
	}

	private ObjectNode repositoryJson(Repo repo) {
		ObjectNode result = _json.createObjectNode();
		result.put("id", repo.hashCode());
		result.put("name", repo._name);
		result.put("full_name", repo._owner + "/" + repo._name);
		result.set("owner", user(repo._owner));
		result.put("private", true);
		result.put("html_url", url() + repo._owner + "/" + repo._name);
		result.put("has_issues", repo._issuesEnabled);
		return result;
	}

	private ObjectNode user(String login) {
		ObjectNode result = _json.createObjectNode();
		result.put("login", login);
		result.put("id", login.hashCode());
		result.put("type", "User");
		result.put("html_url", url() + login);
		return result;
	}

	private JsonNode page(HttpExchange exchange, ArrayNode all) {
		String rest = exchange.getRequestURI().getRawQuery() == null ? "" : "?" + exchange.getRequestURI().getRawQuery();
		String perPage = query(rest, "per_page");
		String page = query(rest, "page");
		int size = perPage == null ? 30 : Integer.parseInt(perPage);
		int number = page == null ? 1 : Integer.parseInt(page);
		ArrayNode result = _json.createArrayNode();
		for (int index = (number - 1) * size; index < Math.min(all.size(), number * size); index++) {
			result.add(all.get(index));
		}
		return result;
	}

	private Token token(String authorization) {
		if (authorization == null) {
			return null;
		}
		int space = authorization.indexOf(' ');
		if (space < 0) {
			return null;
		}
		String scheme = authorization.substring(0, space);
		if (!"Bearer".equalsIgnoreCase(scheme) && !"token".equalsIgnoreCase(scheme)) {
			return null;
		}
		return _tokens.get(authorization.substring(space + 1));
	}

	private ObjectNode error(String message) {
		ObjectNode result = _json.createObjectNode();
		result.put("message", message);
		result.put("documentation_url", "https://docs.github.com/rest");
		return result;
	}

	private void send(HttpExchange exchange, int status, JsonNode body) throws IOException {
		if (body == null) {
			exchange.sendResponseHeaders(status, -1);
			return;
		}
		byte[] answer = _json.writeValueAsBytes(body);
		exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
		exchange.sendResponseHeaders(status, answer.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(answer);
		}
	}

}
