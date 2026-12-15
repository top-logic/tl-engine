/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import com.top_logic.ai.mcp.server.authentication.McpCaller;
import com.top_logic.ai.mcp.server.publication.McpSkill;
import com.top_logic.ai.mcp.server.publication.McpSkillSource;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.modern.McpException;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.server.McpAsyncResponse;
import io.modelcontextprotocol.modern.server.McpFeature;
import io.modelcontextprotocol.modern.server.McpRequestContext;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * The MCP Skills extension {@value #EXTENSION_ID} of the stateless server: {@value #METHOD_LIST} and
 * {@value #METHOD_GET} of the skills of an {@link McpSkillSource}.
 *
 * <p>
 * Announced in {@code server/discover} under {@code extensions}, without
 * {@code resources/directory/read}. The file of a skill is read with {@code resources/read}, see
 * {@link McpStatelessServerAdapter}. Every request resolves the skills anew for its caller, so the
 * answers are private to the caller and are not to be cached.
 * </p>
 *
 * @see <a href="https://modelcontextprotocol.io/extensions/skills/overview">Skills extension</a>
 */
public final class McpSkillsFeature implements McpFeature {

	/**
	 * The identifier of the Skills extension in the {@code extensions} of the server capabilities.
	 */
	public static final String EXTENSION_ID = "io.modelcontextprotocol/skills";

	/**
	 * The method listing the skills.
	 */
	public static final String METHOD_LIST = "skills/list";

	/**
	 * The method answering the entry of one skill by the URI of its file.
	 */
	public static final String METHOD_GET = "skills/get";

	/** JSON key of the URI of a skill file, or of a file of a manifest. */
	public static final String URI = "uri";

	/** JSON key of the front matter of a skill entry. */
	public static final String FRONTMATTER = "frontmatter";

	/** JSON key of the manifest of a skill entry. */
	public static final String RESOURCES = "resources";

	/** JSON key of the digest of a file of a manifest. */
	public static final String DIGEST = "digest";

	/** JSON key of the size of a file of a manifest. */
	public static final String SIZE = "size";

	/** JSON key of the skill entries of a {@value #METHOD_LIST} result. */
	public static final String SKILLS = "skills";

	/** JSON key of the skill entry of a {@value #METHOD_GET} result. */
	public static final String SKILL = "skill";

	/** JSON key of the time a result may be cached for. */
	public static final String TTL_MS = "ttlMs";

	/** JSON key of who may reuse a cached result. */
	public static final String CACHE_SCOPE = "cacheScope";

	/** JSON key of the type of a result. */
	public static final String RESULT_TYPE = "resultType";

	/** JSON key of the metadata of a result. */
	public static final String META = "_meta";

	private final McpSkillSource _skills;

	/**
	 * Creates a {@link McpSkillsFeature}.
	 *
	 * @param skills
	 *        The skills to serve.
	 */
	public McpSkillsFeature(McpSkillSource skills) {
		_skills = Objects.requireNonNull(skills, "skills");
	}

	@Override
	public Set<String> methods() {
		return Set.of(METHOD_LIST, METHOD_GET);
	}

	@Override
	public void capabilities(McpSchema.ServerCapabilities.Builder builder) {
		builder.extension(EXTENSION_ID, Map.of());
	}

	@Override
	public Mono<? extends McpAsyncResponse<? extends McpSchema.Result>> handle(McpRequestContext context,
			Object params) {
		McpCaller caller = McpStatelessServerAdapter.caller(context);
		if (METHOD_GET.equals(context.method())) {
			GetSkillRequest request;
			try {
				request = McpJsonDefaults.getMapper().convertValue(params, GetSkillRequest.class);
			} catch (RuntimeException ex) {
				return Mono.error(McpException.invalidParams("Malformed " + METHOD_GET + " request."));
			}
			if (request == null || request.uri() == null) {
				return Mono.error(McpException.invalidParams("A " + METHOD_GET + " request names the " + URI
					+ " of a skill file."));
			}
			return call(context, () -> McpAsyncResponse.result(GetSkillResult.of(entry(get(caller, request.uri())))));
		}
		return call(context, () -> {
			List<SkillEntry> entries = new ArrayList<>();
			for (McpSkill skill : _skills.skills(caller)) {
				entries.add(entry(skill));
			}
			return McpAsyncResponse.result(ListSkillsResult.of(entries));
		});
	}

	private McpSkill get(McpCaller caller, String uri) {
		String name = McpSkill.nameOf(uri);
		McpSkill skill = name == null ? null : _skills.skill(caller, name);
		if (skill == null) {
			throw McpException.invalidParams("Unknown skill: " + uri, Map.of(URI, uri));
		}
		return skill;
	}

	/**
	 * Runs the given handler on the calling thread for a blocking request, as the SDK runs its own
	 * synchronous handlers, so that it acts in the {@code TLContext} of the request.
	 */
	private static <T> Mono<T> call(McpRequestContext context, Callable<T> handler) {
		Mono<T> result = Mono.fromCallable(handler);
		return context.isBlocking() ? result : result.subscribeOn(Schedulers.boundedElastic());
	}

	/**
	 * The entry of the given skill: the URI of its file, its front matter and the manifest of its
	 * only file.
	 */
	static SkillEntry entry(McpSkill skill) {
		return new SkillEntry(skill.uri(), skill.frontmatter(),
			List.of(new SkillFile(skill.uri(), skill.digest(), skill.size())));
	}

	/**
	 * The parameters of {@value #METHOD_GET}.
	 *
	 * @param uri
	 *        The URI of the skill file.
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	record GetSkillRequest(@JsonProperty(URI) String uri) {
		// Pure value.
	}

	/**
	 * The entry of a skill.
	 *
	 * @param uri
	 *        The URI of the skill's file.
	 * @param frontmatter
	 *        The front matter of the file.
	 * @param resources
	 *        The files of the skill.
	 */
	@JsonInclude(JsonInclude.Include.NON_ABSENT)
	record SkillEntry(
			@JsonProperty(URI) String uri,
			@JsonProperty(FRONTMATTER) Map<String, Object> frontmatter,
			@JsonProperty(RESOURCES) List<SkillFile> resources) {
		// Pure value.
	}

	/**
	 * A file of the manifest of a skill.
	 *
	 * @param uri
	 *        The URI of the file.
	 * @param digest
	 *        The digest of its bytes, {@code sha256:<hex>}.
	 * @param size
	 *        The number of its bytes.
	 */
	record SkillFile(
			@JsonProperty(URI) String uri,
			@JsonProperty(DIGEST) String digest,
			@JsonProperty(SIZE) long size) {
		// Pure value.
	}

	/**
	 * The result of {@value #METHOD_LIST}.
	 */
	@JsonInclude(JsonInclude.Include.NON_ABSENT)
	record ListSkillsResult(
			@JsonProperty(SKILLS) List<SkillEntry> skills,
			@JsonProperty(TTL_MS) Long ttlMs,
			@JsonProperty(CACHE_SCOPE) McpSchema.CacheScope cacheScope,
			@JsonProperty(RESULT_TYPE) String resultType,
			@JsonProperty(META) Map<String, Object> meta) implements McpSchema.CacheableResult {

		static ListSkillsResult of(List<SkillEntry> skills) {
			return new ListSkillsResult(skills, Long.valueOf(0L), McpSchema.CacheScope.PRIVATE,
				McpSchema.ResultType.COMPLETE, null);
		}
	}

	/**
	 * The result of {@value #METHOD_GET}.
	 */
	@JsonInclude(JsonInclude.Include.NON_ABSENT)
	record GetSkillResult(
			@JsonProperty(SKILL) SkillEntry skill,
			@JsonProperty(TTL_MS) Long ttlMs,
			@JsonProperty(CACHE_SCOPE) McpSchema.CacheScope cacheScope,
			@JsonProperty(RESULT_TYPE) String resultType,
			@JsonProperty(META) Map<String, Object> meta) implements McpSchema.CacheableResult {

		static GetSkillResult of(SkillEntry skill) {
			return new GetSkillResult(skill, Long.valueOf(0L), McpSchema.CacheScope.PRIVATE,
				McpSchema.ResultType.COMPLETE, null);
		}
	}

}
