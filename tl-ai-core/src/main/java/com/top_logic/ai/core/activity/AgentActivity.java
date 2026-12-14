/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.activity;

import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.export.PreloadContext;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.BoundChecker;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.TLContext;

/**
 * Reads the recorded runs, sessions and questions the agent activity monitor shows.
 *
 * <p>
 * Only a method given the flag <code>usesSecurity</code> checks access rights. Everything else reads
 * all objects; the caller filters them with
 * {@link #readable(List, boolean, TLStructuredTypePart...)}.
 * </p>
 *
 * @implNote The runs of a period and those in a given state are selected by the database, so that
 *           the monitor does not read the history of months to show a day. The attributes a
 *           computation reads of every run are loaded in one go, see
 *           {@link #withLoaded(Collection, Supplier, TLStructuredTypePart...)}.
 */
class AgentActivity {

	private AgentActivity() {
		// Static utility.
	}

	/** The runs started in the given period, the oldest first. */
	static List<AgentExecution> runs(ActivityPeriod period) {
		return sorted(
			AttributeOperations.instancesInRange(TlAiExecutionFactory.getAgentExecutionType(),
				TlAiExecutionFactory.getStartedAtAgentExecutionAttr().getName(), period.start(), period.end(),
				AgentExecution.class),
			AgentExecution::getStartedAt);
	}

	/**
	 * Those of the given objects that the current user may read the given attributes of.
	 *
	 * <p>
	 * A result computed from the remaining objects tells the user nothing but values they may read.
	 * </p>
	 *
	 * @param objects
	 *        The objects to filter.
	 * @param usesSecurity
	 *        Whether the rights of the current user decide. Otherwise all objects remain.
	 * @param attributes
	 *        The attributes the result is computed from.
	 */
	static <T extends TLObject> List<T> readable(List<T> objects, boolean usesSecurity,
			TLStructuredTypePart... attributes) {
		if (!usesSecurity || objects.isEmpty() || attributes.length == 0) {
			return objects;
		}
		Person user = TLContext.currentUser();
		if (Boolean.TRUE.equals(BoundChecker.isAllowedBypass(user, SimpleBoundCommandGroup.READ))) {
			return objects;
		}
		ModelAccessRights rights = ModelAccessRights.getInstance();
		return withLoaded(objects,
			() -> objects.stream()
				.filter(object -> Arrays.stream(attributes)
					.allMatch(attribute -> rights.isReadAllowed(user, object, attribute)))
				.toList(),
			owningReferences(objects.get(0)));
	}

	/** The reference of the given object to the one whose rights apply to it, see the shipped access policy. */
	private static TLStructuredTypePart[] owningReferences(TLObject object) {
		if (object instanceof AgentExecution) {
			return new TLStructuredTypePart[] { TlAiExecutionFactory.getSessionAgentExecutionAttr() };
		}
		if (object instanceof InteractionRequest) {
			return new TLStructuredTypePart[] { TlAiExecutionFactory.getExecutionInteractionRequestAttr() };
		}
		return new TLStructuredTypePart[0];
	}

	/**
	 * Those of the given runs that the current user may read the given attributes and the account of.
	 *
	 * @see #readable(List, boolean, TLStructuredTypePart...)
	 */
	static List<AgentExecution> readableWithAccount(List<AgentExecution> runs, boolean usesSecurity,
			TLStructuredTypePart... attributes) {
		List<AgentExecution> readable = readable(
			readable(runs, usesSecurity, TlAiExecutionFactory.getSessionAgentExecutionAttr()), usesSecurity,
			attributes);
		if (!usesSecurity) {
			return readable;
		}
		Set<AgentSession> sessions = new HashSet<>(
			readable(sessions(readable), usesSecurity, TlAiExecutionFactory.getOwnerAgentSessionAttr()));
		return readable.stream()
			.filter(run -> run.getSession() == null || sessions.contains(run.getSession()))
			.toList();
	}

	/** The failed ones of the given runs. */
	static List<AgentExecution> failed(List<AgentExecution> runs) {
		return withLoaded(runs, () -> runs.stream().filter(AgentActivity::isFailed).toList(),
			TlAiExecutionFactory.getStatusAgentExecutionAttr());
	}

	/** Whether the given run ended with an error. */
	static boolean isFailed(AgentExecution run) {
		return TlAiExecutionFactory.getERRORExecutionStatusClassifier().equals(run.getStatus());
	}

	/** The runs in progress, the oldest first. */
	static List<AgentExecution> runningRuns() {
		return referers(TlAiExecutionFactory.getRUNNINGExecutionStatusClassifier(),
			TlAiExecutionFactory.getStatusAgentExecutionAttr(), AgentExecution.class, AgentExecution::getStartedAt);
	}

	/** The sessions the given runs belong to, each once. */
	static List<AgentSession> sessions(List<AgentExecution> runs) {
		return withLoaded(runs,
			() -> runs.stream().map(AgentExecution::getSession).filter(session -> session != null).distinct()
				.toList(),
			TlAiExecutionFactory.getSessionAgentExecutionAttr());
	}

	/** The questions asked in the given period, the oldest first. */
	static List<InteractionRequest> requests(ActivityPeriod period) {
		return sorted(
			AttributeOperations.instancesInRange(TlAiExecutionFactory.getInteractionRequestType(),
				TlAiExecutionFactory.getCreatedAtInteractionRequestAttr().getName(), period.start(), period.end(),
				InteractionRequest.class),
			InteractionRequest::getCreatedAt);
	}

	/** The questions still waiting for a person, the oldest first. */
	static List<InteractionRequest> waitingRequests() {
		return referers(TlAiExecutionFactory.getPENDINGInteractionStateClassifier(),
			TlAiExecutionFactory.getStateInteractionRequestAttr(), InteractionRequest.class,
			InteractionRequest::getCreatedAt);
	}

	/** The questions contained in at least one of the given lists, each once, the oldest first. */
	static List<InteractionRequest> union(List<InteractionRequest> first, List<InteractionRequest> second) {
		return sorted(Stream.concat(first.stream(), second.stream()).distinct().toList(),
			InteractionRequest::getCreatedAt);
	}

	/** The period spanning all recorded runs the current user may read the start of. */
	static ActivityPeriod wholePeriod(boolean usesSecurity) {
		List<AgentExecution> runs = readable(
			MetaElementUtil.getAllInstancesOf(TlAiExecutionFactory.getAgentExecutionType(), AgentExecution.class),
			usesSecurity, TlAiExecutionFactory.getStartedAtAgentExecutionAttr());
		return withLoaded(runs, () -> {
			Date oldest = null;
			Date newest = null;
			for (AgentExecution run : runs) {
				Date start = run.getStartedAt();
				if (start == null) {
					continue;
				}
				oldest = oldest == null || start.before(oldest) ? start : oldest;
				newest = newest == null || start.after(newest) ? start : newest;
			}
			return ActivityPeriod.spanning(oldest, newest);
		}, TlAiExecutionFactory.getStartedAtAgentExecutionAttr());
	}

	/** The billable tokens of the given run: input plus output, without the cache traffic. */
	static long billableTokens(AgentExecution run) {
		return count(run.getInputTokens()) + count(run.getOutputTokens());
	}

	/** The given count of tokens, 0 for a count that was not recorded. */
	static long count(Long tokens) {
		return tokens == null ? 0 : tokens.longValue();
	}

	/** The given computation, with the given attributes of the given objects loaded in one go. */
	static <T> T withLoaded(Collection<? extends TLObject> objects, Supplier<T> computation,
			TLStructuredTypePart... attributes) {
		try (PreloadContext context = new PreloadContext()) {
			for (TLStructuredTypePart attribute : attributes) {
				MetaElementUtil.preloadAttribute(context, objects, attribute);
			}
			return computation.get();
		}
	}

	/** The name of the given model element in the language of the current user. */
	static String label(Object modelElement) {
		return MetaLabelProvider.INSTANCE.getLabel(modelElement);
	}

	private static <T extends TLObject> List<T> referers(TLObject target, TLReference reference, Class<T> type,
			Function<T, Date> time) {
		return sorted(target.tReferers(reference).stream().map(type::cast).toList(), time);
	}

	private static <T> List<T> sorted(List<T> objects, Function<T, Date> time) {
		return objects.stream()
			.sorted(Comparator.comparing(time, Comparator.nullsLast(Comparator.naturalOrder())))
			.toList();
	}
}
