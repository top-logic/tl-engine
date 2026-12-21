/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.basic.Logger;
import com.top_logic.basic.TLID;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolReferenceContent;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.provider.ToolLoading;

/**
 * Layered tool catalog that grows at runtime.
 *
 * <p>
 * Three layers, always advertised in this order: the frozen base catalog of the agent's own tools,
 * the framework overlays every agent gets ({@code loadSkill}, {@code listTools}), and the appended
 * overlays: the skills a run loaded and the tools of MCP servers the person signed in at while the
 * agent ran, in the order they came. The first two are the catalog's <em>stable prefix</em>: they are
 * fixed when the agent is built and never change afterwards, whatever a run loads.
 * </p>
 *
 * <p>
 * That order is a prompt-cache contract, not a detail (Gitea #346). Anthropic serialises a request
 * as tools, then system prompt, then messages, and re-uses the cached prefix up to an explicit
 * breakpoint; {@code OpenAI}-compatible endpoints re-use the longest common prefix automatically.
 * Under both rules a tool <em>appended</em> behind everything that was there before leaves that
 * prefix byte-identical, while a tool inserted into it - or the same tools sent in another order -
 * throws the whole prefix away. Hence: skill overlays are appended, in load order, and a skill restored
 * from a previous run of the same session lands exactly where loading it would have put it.
 * </p>
 *
 * <p>
 * Skill overlays are bounded. A session's catalog outlives its runs, so an append-only catalog let
 * an agent grow from its three advertised tools to everything its skills could reach and never
 * shrink again. At most {@link #DEFAULT_MAX_SKILL_OVERLAYS} skills keep their tools loaded; loading
 * one more drops the overlay whose tools were used longest ago. The model is told, and a call for an
 * evicted tool is answered with "load that skill" rather than "no such tool", because
 * {@link #isReachableBySkill(String)} still knows it.
 * </p>
 *
 * <p>
 * That is {@link ToolLoading#APPEND}. The other two ways keep the tools of the request the same when a
 * skill is loaded, because a model whose thinking is bound to the tools loses all of it otherwise. The
 * requests then hold the tools of all {@link #declareSkills declared} skills, in the order of the
 * skills, and no skill is evicted. With {@link ToolLoading#UPFRONT}, they belong to the stable prefix
 * and are callable without loading the skill. With {@link ToolLoading#DEFERRED}, they follow the stable
 * prefix and are callable when their skill is loaded or the conversation references them. Which way
 * applies is decided anew with each {@link #offer(ToolLoading, List, Predicate) request}.
 * </p>
 *
 * <p>
 * Thread-safe for concurrent reads during overlay additions.
 * </p>
 *
 * @see ToolCatalog
 */
public class DynamicToolCatalog implements ToolRegistry {

	/**
	 * How many skills may keep their tools in the catalog at once.
	 *
	 * <p>
	 * A ceiling on what every request of a long session pays for, not a judgement about how many
	 * skills a task needs: a run that needs a ninth skill gets it, and pays for it by giving up the
	 * one it has not used for longest. Eight is well above what the shipped agents' tasks reach and
	 * far below the point at which the tool array crowds out the conversation.
	 * </p>
	 */
	public static final int DEFAULT_MAX_SKILL_OVERLAYS = 8;

	/**
	 * One appended overlay: a loaded skill and the tools it brought, or the tools of an MCP server.
	 *
	 * @param skillId
	 *        The skill, <code>null</code> for the tools of a server.
	 * @param tools
	 *        The tools.
	 * @param order
	 *        When it was appended, by the ticks of {@link #_clock}.
	 * @param deferrable
	 *        Whether a tool result of the conversation references the tools of the server, so that they
	 *        can be deferred. Without meaning for a skill.
	 */
	private record Appended(String skillId, ToolCatalog tools, long order, boolean deferrable) {
		boolean isSkill() {
			return skillId != null;
		}
	}

	private final ToolCatalog _base;

	/**
	 * The account whose run built the catalog, <code>null</code> for a catalog of no account. See
	 * {@link #serves(TLID)}.
	 */
	private final TLID _account;

	/** The framework's own overlays. Part of the stable prefix, so kept apart from the skills'. */
	private final CopyOnWriteArrayList<ToolCatalog> _framework = new CopyOnWriteArrayList<>();

	private final int _maxSkillOverlays;

	/** Guards {@link #_skills} and {@link #_servers}; readers use {@link #_snapshot} instead. */
	private final Object _skillLock = new Object();

	/** Loaded skills in load order. Guarded by {@link #_skillLock}. */
	private final Map<String, Appended> _skills = new LinkedHashMap<>();

	/** The tools of MCP servers the person signed in at, by server. Guarded by {@link #_skillLock}. */
	private final Map<String, Appended> _servers = new LinkedHashMap<>();

	/**
	 * Immutable publication of {@link #_skills} and {@link #_servers} in the order they came, so a
	 * tool call never takes the lock.
	 */
	private volatile List<Appended> _snapshot = List.of();

	/** When each loaded skill's tools were last called, by the ticks of {@link #_clock}. */
	private final Map<String, Long> _lastUse = new LinkedHashMap<>();

	private final AtomicLong _clock = new AtomicLong();

	private Set<String> _reachableBySkill = Set.of();

	/** The permitted tools of each skill the agent offers, see {@link #declareSkills}. */
	private volatile Map<String, ToolCatalog> _declared = Map.of();

	/** The skills loaded, see {@link #declareSkills}. */
	private Supplier<? extends Collection<String>> _loadedSkills = this::skillOverlays;

	/** Told about a skill that is not loaded any more, see {@link #declareSkills}. */
	private Consumer<String> _onUnload = skillId -> {
		// Nothing to forget.
	};

	/** How the tools of skills are offered in the last request. */
	private volatile ToolLoading _loading = ToolLoading.APPEND;

	/** The tools the conversation of the last request references, with {@link ToolLoading#DEFERRED}. */
	private volatile Set<String> _referenced = Set.of();

	/** Run when the conversation this catalog serves was compacted. */
	private final CopyOnWriteArrayList<Runnable> _compactionListeners = new CopyOnWriteArrayList<>();

	/**
	 * Creates a dynamic catalog backed by the given frozen base catalog.
	 */
	public DynamicToolCatalog(ToolCatalog base) {
		this(base, DEFAULT_MAX_SKILL_OVERLAYS);
	}

	/**
	 * Creates a dynamic catalog for the run of the given account, <code>null</code> for no account.
	 *
	 * @see #serves(TLID)
	 */
	public DynamicToolCatalog(ToolCatalog base, TLID account) {
		this(base, DEFAULT_MAX_SKILL_OVERLAYS, account);
	}

	/**
	 * Creates a dynamic catalog with an explicit ceiling on loaded skill overlays.
	 *
	 * @param maxSkillOverlays
	 *        How many skills may keep their tools loaded at once; must be positive.
	 */
	public DynamicToolCatalog(ToolCatalog base, int maxSkillOverlays) {
		this(base, maxSkillOverlays, null);
	}

	private DynamicToolCatalog(ToolCatalog base, int maxSkillOverlays, TLID account) {
		if (!base.isFrozen()) {
			throw new IllegalArgumentException("Base catalog must be frozen.");
		}
		if (maxSkillOverlays <= 0) {
			throw new IllegalArgumentException("At least one skill overlay must fit.");
		}
		_base = base;
		_maxSkillOverlays = maxSkillOverlays;
		_account = account;
	}

	/**
	 * Whether the catalog may serve a later run of the given account.
	 *
	 * <p>
	 * Only the account it was built for: its tools are those this account may use, among them the
	 * tools that MCP servers in the context of the person offer this account.
	 * </p>
	 */
	public boolean serves(TLID account) {
		return Objects.equals(_account, account);
	}

	/**
	 * Declares which tools an unloaded skill of this agent would bring.
	 *
	 * <p>
	 * Not used for lookup - a skill's tools only become callable when it is loaded. It is used to
	 * tell the model <em>why</em> a tool is absent: a name in this set means "load the skill", a name
	 * outside it means this agent does not carry the tool at all. It answers the same for a skill
	 * that was evicted, which is what makes eviction recoverable.
	 * </p>
	 *
	 * @param names
	 *        Every tool name declared by any skill this agent offers.
	 */
	public void setReachableBySkill(Set<String> names) {
		_reachableBySkill = Set.copyOf(names);
	}

	@Override
	public boolean isReachableBySkill(String name) {
		return _reachableBySkill.contains(name);
	}

	/**
	 * Declares the tools of all skills the agent offers, for the ways to offer them before the skill is
	 * loaded.
	 *
	 * @param tools
	 *        The tools each skill brings the account of the run, by skill ID in the order of the skills:
	 *        exactly the tools loading it would add. A tool the agent has anyway may be among them.
	 * @param loadedSkills
	 *        The skills currently loaded, including those without an overlay of their own.
	 * @param onUnload
	 *        Told the ID of a skill whose tools the model does not see any more, so that loading it again
	 *        makes them available.
	 */
	public void declareSkills(Map<String, ToolCatalog> tools, Supplier<? extends Collection<String>> loadedSkills,
			Consumer<String> onUnload) {
		_declared = Collections.unmodifiableMap(new LinkedHashMap<>(tools));
		_loadedSkills = loadedSkills;
		_onUnload = onUnload;
	}

	/**
	 * Appends a frozen framework overlay - a tool every agent carries, such as {@code loadSkill}.
	 *
	 * <p>
	 * Part of the stable prefix, so it goes in front of every skill overlay however late it is
	 * added. {@code AgentFactory} builds these after the {@code SkillTool} whose state they report,
	 * by which time a restored skill may already be loaded.
	 * </p>
	 */
	public void addOverlay(ToolCatalog overlay) {
		if (!overlay.isFrozen()) {
			throw new IllegalArgumentException("Overlay catalog must be frozen.");
		}
		_framework.add(overlay);
	}

	/**
	 * Appends the tools of one loaded skill, evicting the least recently used skills if that puts
	 * the catalog over its ceiling.
	 *
	 * <p>
	 * Only {@link ToolLoading#APPEND} has a ceiling: otherwise an eviction would not make the requests
	 * smaller.
	 * </p>
	 *
	 * @param skillId
	 *        The skill these tools came with. Loading the same id twice replaces nothing and
	 *        evicts nothing.
	 * @param overlay
	 *        The skill's tools, frozen.
	 * @return The skills evicted to make room, in the order they were dropped. Empty in the normal
	 *         case; the caller has to tell the model about a non-empty one.
	 */
	public List<String> addSkillOverlay(String skillId, ToolCatalog overlay) {
		return addSkillOverlay(skillId, overlay, _loading == ToolLoading.APPEND);
	}

	/**
	 * Appends the tools of a skill an earlier run of the session loaded, without evicting another one.
	 *
	 * <p>
	 * The session may have loaded more skills than the ceiling allows, for a model that has none.
	 * </p>
	 *
	 * @see #addSkillOverlay(String, ToolCatalog)
	 */
	public void restoreSkillOverlay(String skillId, ToolCatalog overlay) {
		addSkillOverlay(skillId, overlay, false);
	}

	private List<String> addSkillOverlay(String skillId, ToolCatalog overlay, boolean evict) {
		if (!overlay.isFrozen()) {
			throw new IllegalArgumentException("Overlay catalog must be frozen.");
		}
		List<String> evicted = new ArrayList<>();
		synchronized (_skillLock) {
			if (_skills.containsKey(skillId)) {
				return List.of();
			}
			long now = _clock.incrementAndGet();
			_skills.put(skillId, new Appended(skillId, overlay, now, false));
			_lastUse.put(skillId, now);
			while (evict && _skills.size() > _maxSkillOverlays) {
				String victim = leastRecentlyUsed(skillId);
				if (victim == null) {
					break;
				}
				_skills.remove(victim);
				_lastUse.remove(victim);
				evicted.add(victim);
			}
			publish();
		}
		if (!evicted.isEmpty()) {
			Logger.info("Skill overlay ceiling of " + _maxSkillOverlays + " reached loading '"
				+ skillId + "'; unloaded " + evicted, DynamicToolCatalog.class);
		}
		return evicted;
	}

	/**
	 * Appends the tools an MCP server offers the person, after the person signed in there while the
	 * agent ran and the result of a tool call references them.
	 *
	 * <p>
	 * Not part of the stable prefix, and never evicted: the person signed in for this agent, and
	 * the tools stay as long as the catalog. Appending the same server again replaces its tools, e.g.
	 * after a new sign-in.
	 * </p>
	 *
	 * <p>
	 * With {@link ToolLoading#DEFERRED}, the tools are deferred as long as the conversation references
	 * them, so that the sign-in does not change what precedes the thinking of the model. When the
	 * references are gone, e.g. after a compaction, they are offered like the agent's own tools.
	 * </p>
	 *
	 * @param overlay
	 *        The tools of the server for the person, frozen.
	 */
	public void addServerOverlay(String server, ToolCatalog overlay) {
		if (!overlay.isFrozen()) {
			throw new IllegalArgumentException("Overlay catalog must be frozen.");
		}
		synchronized (_skillLock) {
			Appended present = _servers.get(server);
			putServer(server, overlay, present == null || present.deferrable());
		}
	}

	/** Replaces the tools of the server. Call under the lock. */
	private void putServer(String server, ToolCatalog overlay, boolean deferrable) {
		_servers.remove(server);
		_servers.put(server, new Appended(null, overlay, _clock.incrementAndGet(), deferrable));
		publish();
	}

	/**
	 * Appends those of the given tools of an MCP server that the catalog does not offer yet, e.g.
	 * in a later turn after the person signed in at the server outside the run.
	 *
	 * <p>
	 * The tools the server appended before stay, so that a tool the model was offered in an
	 * earlier turn is not taken away.
	 * </p>
	 *
	 * @return The names of the tools appended, empty when the catalog offered all of them.
	 */
	public List<String> addMissingServerTools(String server, List<Tool> tools) {
		synchronized (_skillLock) {
			List<Tool> missing = tools.stream().filter(tool -> getTool(tool.name()) == null).toList();
			if (missing.isEmpty()) {
				return List.of();
			}
			ToolCatalog merged = new ToolCatalog();
			Appended present = _servers.get(server);
			if (present != null) {
				present.tools().tools().forEach(merged::register);
			}
			missing.forEach(merged::register);
			// No tool call of the conversation announces them.
			putServer(server, merged.freeze(), false);
			return missing.stream().map(Tool::name).toList();
		}
	}

	/**
	 * The tools that MCP servers appended to the catalog, e.g. after the person signed in, in the
	 * order they came.
	 */
	public List<Tool> serverTools() {
		synchronized (_skillLock) {
			List<Tool> result = new ArrayList<>();
			for (Appended appended : _servers.values()) {
				result.addAll(appended.tools().tools());
			}
			return result;
		}
	}

	/**
	 * Registers a callback for {@link #historyCompacted()}.
	 *
	 * <p>
	 * The instructions that came with the tools of a skill may have been summarized away.
	 * {@code SkillTool} listens so that a reload delivers the text again. Whether the model still sees
	 * the tools is checked with each {@link #offer(ToolLoading, List, Predicate) request}.
	 * </p>
	 */
	public void onHistoryCompacted(Runnable listener) {
		_compactionListeners.add(listener);
	}

	@Override
	public void historyCompacted() {
		for (Runnable listener : _compactionListeners) {
			listener.run();
		}
	}

	/**
	 * The skills whose tools this catalog currently advertises, in the order they were loaded.
	 */
	@Override
	public List<String> loadedSkills() {
		List<String> ids = new ArrayList<>();
		for (Appended overlay : _snapshot) {
			if (overlay.isSkill()) {
				ids.add(overlay.skillId());
			}
		}
		return List.copyOf(ids);
	}

	@Override
	public Tool getTool(String name) {
		Tool tool = carriedTool(name);
		if (tool == null && (_loading == ToolLoading.UPFRONT || _referenced.contains(name))) {
			return declaredTool(name);
		}
		return tool;
	}

	/**
	 * The tool of that name if the agent has it or a loaded skill brought it, whatever the last request
	 * offered.
	 */
	public Tool carriedTool(String name) {
		Tool tool = stableTool(name);
		if (tool != null) {
			return tool;
		}
		for (Appended overlay : _snapshot) {
			tool = overlay.tools().getTool(name);
			if (tool != null) {
				return tool;
			}
		}
		return null;
	}

	private Tool stableTool(String name) {
		Tool tool = _base.getTool(name);
		if (tool != null) {
			return tool;
		}
		for (ToolCatalog overlay : _framework) {
			tool = overlay.getTool(name);
			if (tool != null) {
				return tool;
			}
		}
		return null;
	}

	private Tool declaredTool(String name) {
		for (ToolCatalog skill : _declared.values()) {
			Tool tool = skill.getTool(name);
			if (tool != null) {
				return tool;
			}
		}
		return null;
	}

	@Override
	public List<ToolSchema> toolSchemas(Predicate<Tool> filter) {
		Map<String, ToolSchema> merged = stablePrefix(filter);
		for (Appended overlay : _snapshot) {
			addSchemas(merged, overlay.tools(), filter);
		}
		Set<String> referenced = _referenced;
		if (!referenced.isEmpty()) {
			for (ToolCatalog skill : _declared.values()) {
				addSchemas(merged, skill, filter.and(tool -> referenced.contains(tool.name())));
			}
		}
		return List.copyOf(merged.values());
	}

	@Override
	public ToolOffer offer(ToolLoading loading, List<Message> history, Predicate<Tool> filter) {
		synchronized (_skillLock) {
			_loading = loading;
			_referenced = Set.of();
			// A request needs a tool that is not deferred.
			if (loading != ToolLoading.DEFERRED || stablePrefix(filter).isEmpty()) {
				return ToolRegistry.super.offer(loading, history, filter);
			}
			Set<String> referenced = ToolReferenceContent.namesIn(history);
			settleServers(referenced, filter);

			Map<String, ToolSchema> stable = stablePrefix(filter);
			Map<String, ToolSchema> appended = new LinkedHashMap<>();
			Map<String, ToolSchema> deferred = new LinkedHashMap<>();
			for (Appended overlay : _snapshot) {
				if (!overlay.isSkill() && !overlay.deferrable()) {
					addSchemas(appended, overlay.tools(), filter);
				}
			}
			appended.keySet().removeAll(stable.keySet());
			for (ToolCatalog skill : _declared.values()) {
				addSchemas(deferred, skill, filter);
			}
			for (Appended overlay : _snapshot) {
				if (overlay.isSkill() || overlay.deferrable()) {
					addSchemas(deferred, overlay.tools(), filter);
				}
			}
			deferred.keySet().removeAll(stable.keySet());
			deferred.keySet().removeAll(appended.keySet());

			List<String> unloaded = unloadSkills(deferred.keySet(), referenced);
			_referenced = referenced;

			List<ToolSchema> tools = new ArrayList<>(stable.values());
			tools.addAll(deferred.values());
			tools.addAll(appended.values());
			return new ToolOffer(List.copyOf(tools), stable.size(), Set.copyOf(deferred.keySet()), loadedSkills(),
				unloaded);
		}
	}

	/**
	 * Offers the tools of a server whose references are gone from the conversation like the agent's own
	 * tools from now on: no call of the model would bring the references back. Call under the lock.
	 */
	private void settleServers(Set<String> referenced, Predicate<Tool> filter) {
		for (Map.Entry<String, Appended> entry : _servers.entrySet()) {
			Appended overlay = entry.getValue();
			if (overlay.deferrable()
				&& !overlay.tools().tools(filter).stream().allMatch(tool -> referenced.contains(tool.name()))) {
				entry.setValue(new Appended(null, overlay.tools(), overlay.order(), false));
			}
		}
		publish();
	}

	/**
	 * Unloads the skills of which the model does not see all tools any more. Call under the lock.
	 *
	 * <p>
	 * That is decided by the conversation alone, so it holds whatever took the references out of it: a
	 * compaction, a removed turn, a withdrawn run.
	 * </p>
	 *
	 * @param deferred
	 *        The deferred tools of the request.
	 * @param referenced
	 *        The tools the conversation references.
	 * @return The unloaded skills.
	 */
	private List<String> unloadSkills(Set<String> deferred, Set<String> referenced) {
		List<String> loaded = List.copyOf(_loadedSkills.get());
		List<String> unloaded = new ArrayList<>();
		for (String skillId : loaded) {
			if (deferredTools(skillId, deferred).anyMatch(name -> !referenced.contains(name))) {
				unloaded.add(skillId);
				_skills.remove(skillId);
				_lastUse.remove(skillId);
			}
		}
		if (unloaded.isEmpty()) {
			return unloaded;
		}
		publish();
		for (String skillId : loaded) {
			// A tool of several skills is in the overlay of the first one only.
			if (!unloaded.contains(skillId)
				&& deferredTools(skillId, deferred).anyMatch(name -> carriedTool(name) == null)) {
				unloaded.add(skillId);
				_skills.remove(skillId);
				_lastUse.remove(skillId);
			}
		}
		publish();
		unloaded.forEach(_onUnload);
		return List.copyOf(unloaded);
	}

	/** The names of those tools of the skill that are among the given deferred ones. */
	private Stream<String> deferredTools(String skillId, Set<String> deferred) {
		ToolCatalog tools = _declared.get(skillId);
		if (tools == null) {
			Appended overlay = _skills.get(skillId);
			if (overlay == null) {
				return Stream.empty();
			}
			tools = overlay.tools();
		}
		return tools.tools().stream().map(Tool::name).filter(deferred::contains);
	}

	private List<String> skillOverlays() {
		return List.copyOf(_skills.keySet());
	}

	private static void addSchemas(Map<String, ToolSchema> schemas, ToolCatalog tools, Predicate<Tool> filter) {
		for (ToolSchema schema : tools.toolSchemas(filter)) {
			schemas.putIfAbsent(schema.name(), schema);
		}
	}

	@Override
	public int stableToolCount(Predicate<Tool> filter) {
		return stablePrefix(filter).size();
	}

	/**
	 * The schemas that are fixed for the agent's lifetime, keyed by name in advertising order. With
	 * {@link ToolLoading#UPFRONT}, the tools of all skills are among them.
	 */
	private Map<String, ToolSchema> stablePrefix(Predicate<Tool> filter) {
		Map<String, ToolSchema> merged = new LinkedHashMap<>();
		addSchemas(merged, _base, filter);
		for (ToolCatalog overlay : _framework) {
			addSchemas(merged, overlay, filter);
		}
		if (_loading == ToolLoading.UPFRONT) {
			for (ToolCatalog skill : _declared.values()) {
				addSchemas(merged, skill, filter);
			}
		}
		return merged;
	}

	@Override
	public ToolResultMessage execute(ToolCall toolCall, ToolContext context) {
		Tool tool = getTool(toolCall.name());
		if (tool == null) {
			Instant start = Instant.now();
			return ToolCatalog.failedResult(toolCall, start,
				ToolCatalog.unknownToolMessage(toolCall, this, context));
		}
		touchOwner(toolCall.name());
		return ToolCatalog.executeTool(tool, toolCall, context);
	}

	/**
	 * Records that the skill owning the named tool is still in use.
	 *
	 * <p>
	 * A skill counts as used when one of its tools is <em>called</em>, not when it merely sits in
	 * the catalog: the point of the ceiling is to drop what the run has stopped working with.
	 * </p>
	 */
	private void touchOwner(String toolName) {
		for (Appended overlay : _snapshot) {
			if (overlay.isSkill() && overlay.tools().getTool(toolName) != null) {
				synchronized (_skillLock) {
					if (_skills.containsKey(overlay.skillId())) {
						_lastUse.put(overlay.skillId(), _clock.incrementAndGet());
					}
				}
				return;
			}
		}
	}

	/** The loaded skill used longest ago, never the one just loaded. Call under the lock. */
	private String leastRecentlyUsed(String justLoaded) {
		String victim = null;
		long oldest = Long.MAX_VALUE;
		for (String skillId : _skills.keySet()) {
			if (skillId.equals(justLoaded)) {
				continue;
			}
			long used = _lastUse.getOrDefault(skillId, 0L);
			if (used < oldest) {
				oldest = used;
				victim = skillId;
			}
		}
		return victim;
	}

	/** Republishes the read-side snapshot. Call under the lock. */
	private void publish() {
		List<Appended> appended = new ArrayList<>(_skills.values());
		appended.addAll(_servers.values());
		appended.sort(Comparator.comparingLong(Appended::order));
		_snapshot = List.copyOf(appended);
	}
}
