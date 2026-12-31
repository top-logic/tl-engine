/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.jira;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.top_logic.tracker.jira.JiraEdition;

/**
 * The answers of Jira as the published OpenAPI descriptions show them, read from the trimmed
 * descriptions the clients of {@code tl-tracker-jira} are generated from
 * ({@code src/main/openapi}): the templates of the answers of {@link JiraTestServer}.
 */
public final class JiraExamples {

	/**
	 * System property naming the trimmed description of the Jira Cloud platform REST API.
	 */
	public static final String CLOUD_DESCRIPTION_PROPERTY = "tl.tracker.jira.cloud.description";

	/**
	 * System property naming the trimmed description the client for Jira Data Center is generated from.
	 */
	public static final String DATACENTER_DESCRIPTION_PROPERTY = "tl.tracker.jira.datacenter.description";

	private static final String JSON_CONTENT = "application/json";

	private static final ObjectMapper JSON = new ObjectMapper();

	private final JiraEdition _edition;

	private final JsonNode _description;

	private JiraExamples(JiraEdition edition, JsonNode description) {
		_edition = edition;
		_description = description;
	}

	/**
	 * The examples of the given edition, from its description.
	 */
	public static JiraExamples of(JiraEdition edition) throws IOException {
		String property =
			edition == JiraEdition.CLOUD ? CLOUD_DESCRIPTION_PROPERTY : DATACENTER_DESCRIPTION_PROPERTY;
		String file = System.getProperty(property);
		if (file == null) {
			throw new IllegalStateException("No description of " + edition + " in the system property " + property
				+ ", see the surefire configuration of tl-tracker-jira.");
		}
		return new JiraExamples(edition, JSON.readTree(Files.readString(Path.of(file))));
	}

	/**
	 * The answer of the given operation with the given status, as the description shows it.
	 *
	 * @param method
	 *        The method in lower case, e.g. {@code get}.
	 * @param path
	 *        The path of the operation in the description, e.g. {@code /rest/api/3/myself}.
	 * @param status
	 *        The HTTP status, e.g. {@code 200}.
	 * @return A new copy of the answer.
	 */
	public JsonNode answer(String method, String path, int status) {
		JsonNode content = _description.path("paths").path(path).path(method).path("responses")
			.path(String.valueOf(status)).path("content").path(JSON_CONTENT);
		if (content.isMissingNode()) {
			throw new IllegalArgumentException("The description of " + _edition + " has no answer " + status + " of "
				+ method + " " + path + ".");
		}
		JsonNode example = content.path("example");
		if (example.isMissingNode()) {
			throw new IllegalArgumentException("No example of " + method + " " + path + ".");
		}
		try {
			return example.isTextual() ? JSON.readTree(example.asText()) : example.deepCopy();
		} catch (IOException ex) {
			throw new IllegalArgumentException("Invalid example of " + method + " " + path + ".", ex);
		}
	}

}
