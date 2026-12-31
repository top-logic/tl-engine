/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.gitea;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import com.top_logic.basic.credential.CredentialProvider;

/**
 * A Gitea of the version the client is generated from, with the administrator {@link #ADMIN}.
 */
final class GiteaContainer extends GenericContainer<GiteaContainer> {

	/**
	 * An administrator, who owns the repositories.
	 */
	static final String ADMIN = "admin1";

	/**
	 * The scopes a connection needs.
	 */
	static final String SCOPES = "write:issue,read:repository,read:user";

	/**
	 * The largest attachment, in MiB.
	 */
	static final int MAX_ATTACHMENT = 1;

	/** The system property with the image, set by the build. */
	private static final String IMAGE = "tl.tracker.gitea.image";

	private static final int PORT = 3000;

	private final HttpClient _http = HttpClient.newHttpClient();

	private String _token;

	private GiteaContainer(Map<String, String> environment) {
		super(System.getProperty(IMAGE));
		withExposedPorts(Integer.valueOf(PORT));
		withEnv("GITEA__security__INSTALL_LOCK", "true");
		withEnv("GITEA__database__DB_TYPE", "sqlite3");
		// Issues are found as soon as they are filed.
		withEnv("GITEA__indexer__ISSUE_INDEXER_TYPE", "db");
		withEnv("GITEA__attachment__MAX_SIZE", Integer.toString(MAX_ATTACHMENT));
		withEnv(environment);
		waitingFor(Wait.forHttp("/api/v1/version").forPort(PORT).withStartupTimeout(Duration.ofMinutes(2)));
	}

	/**
	 * Starts a Gitea with the given additional settings.
	 */
	static GiteaContainer run(Map<String, String> environment) {
		GiteaContainer result = new GiteaContainer(environment);
		result.start();
		try {
			result.createUser(ADMIN, "--admin");
			result._token = result.accessToken(ADMIN, "all");
		} catch (Exception ex) {
			result.stop();
			throw new IllegalStateException(ex);
		}
		return result;
	}

	/**
	 * The URL of the server.
	 */
	String url() {
		return "http://" + getHost() + ":" + getMappedPort(PORT) + "/";
	}

	/**
	 * Creates a user.
	 */
	void createUser(String name, String... options) throws Exception {
		List<String> command = new ArrayList<>(List.of("admin", "user", "create", "--username", name, "--password",
			"Secret-" + name, "--email", name + "@example.com", "--must-change-password=false"));
		command.addAll(Arrays.asList(options));
		gitea(command.toArray(String[]::new));
	}

	/**
	 * Creates an access token of a user.
	 */
	String accessToken(String user, String scopes) throws Exception {
		return gitea("admin", "user", "generate-access-token", "--username", user, "--token-name",
			UUID.randomUUID().toString(), "--scopes", scopes, "--raw").trim();
	}

	/**
	 * Creates a repository of {@link #ADMIN} with a name starting with the given one.
	 *
	 * @return The full name.
	 */
	String createRepository(String prefix) throws IOException, InterruptedException {
		String name = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
		api("POST", "user/repos", "{\"name\": \"" + name + "\", \"auto_init\": true}");
		return ADMIN + "/" + name;
	}

	/**
	 * Sends a request of the administrator to the API.
	 */
	void api(String method, String path, String body) throws IOException, InterruptedException {
		HttpResponse<String> answer = _http.send(HttpRequest.newBuilder(URI.create(url() + "api/v1/" + path))
			.header(CredentialProvider.AUTHORIZATION, "token " + _token)
			.header("Content-Type", "application/json")
			.method(method, HttpRequest.BodyPublishers.ofString(body))
			.build(), HttpResponse.BodyHandlers.ofString());
		if (answer.statusCode() / 100 != 2) {
			throw new IOException(method + " " + path + ": " + answer.statusCode() + " " + answer.body());
		}
	}

	private String gitea(String... arguments) throws Exception {
		List<String> command = new ArrayList<>(List.of("su-exec", "git", "gitea"));
		command.addAll(Arrays.asList(arguments));
		ExecResult result = execInContainer(command.toArray(String[]::new));
		if (result.getExitCode() != 0) {
			throw new IllegalStateException("gitea " + arguments[2] + " failed: " + result.getStderr());
		}
		return result.getStdout();
	}

}
