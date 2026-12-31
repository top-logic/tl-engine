/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.trac;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;

/**
 * A Trac with its XML-RPC interface, built from the {@code Dockerfile} of the module
 * ({@code src/test/docker/trac}): the users {@link #USER} and {@link #VIEWER}, the components
 * {@link #ALPHA} and {@code beta}, more created by {@link #addComponent(String)}.
 */
final class TracContainer extends GenericContainer<TracContainer> {

	/**
	 * The user with the permissions on the tickets.
	 */
	static final String USER = "editor";

	/**
	 * The password of {@link #USER}.
	 */
	static final String PASSWORD = "editor-password";

	/**
	 * A user who may read tickets only.
	 */
	static final String VIEWER = "viewer";

	/**
	 * The password of {@link #VIEWER}.
	 */
	static final String VIEWER_PASSWORD = "viewer-password";

	/**
	 * A component of the environment.
	 */
	static final String ALPHA = "alpha";

	/** The image, kept by Docker for the next run. */
	private static final String IMAGE = "tl-tracker-trac-test:1.6-18657";

	private static final Path DOCKERFILE = Path.of("src/test/docker/trac");

	private static final String ENVIRONMENT = "/trac/env";

	private static final int PORT = 8000;

	private static final int UNAUTHORIZED = 401;

	private TracContainer() {
		super(new ImageFromDockerfile(IMAGE, false).withFileFromPath(".", DOCKERFILE));
		withExposedPorts(Integer.valueOf(PORT));
		waitingFor(Wait.forHttp("/login/rpc").forPort(PORT).forStatusCode(UNAUTHORIZED)
			.withStartupTimeout(Duration.ofMinutes(1)));
	}

	/**
	 * Starts a Trac.
	 */
	static TracContainer run() {
		TracContainer result = new TracContainer();
		result.start();
		return result;
	}

	/**
	 * The URL of the environment.
	 */
	String url() {
		return "http://" + getHost() + ":" + getMappedPort(PORT) + "/";
	}

	/**
	 * Adds a component to the environment, owned by {@link #USER}.
	 */
	void addComponent(String name) throws Exception {
		ExecResult result = execInContainer("trac-admin", ENVIRONMENT, "component", "add", name, USER);
		if (result.getExitCode() != 0) {
			throw new IllegalStateException("Cannot add a component: " + result);
		}
	}

	/**
	 * The names of the attachments of a ticket.
	 */
	List<String> attachments(int number) throws Exception {
		return python("print('\\n'.join(a.filename for a in Attachment.select(env, 'ticket', " + number + ")))")
			.lines().filter(line -> !line.isBlank()).toList();
	}

	/**
	 * The content of an attachment of a ticket.
	 */
	String attachment(int number, String name) throws Exception {
		return python("print(Attachment(env, 'ticket', " + number + ", sys.argv[1]).open().read().decode(), end='')",
			name);
	}

	private String python(String script, String... arguments) throws Exception {
		List<String> command = new ArrayList<>(List.of("env", "PYTHONIOENCODING=utf-8", "python3", "-c",
			"import sys\nfrom trac.env import open_environment\nfrom trac.attachment import Attachment\n"
				+ "env = open_environment('" + ENVIRONMENT + "')\n" + script));
		command.addAll(List.of(arguments));
		ExecResult result = execInContainer(command.toArray(String[]::new));
		if (result.getExitCode() != 0) {
			throw new IllegalStateException("The script failed: " + result);
		}
		return result.getStdout();
	}

}
