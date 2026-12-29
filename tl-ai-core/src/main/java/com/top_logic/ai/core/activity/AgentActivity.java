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
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.top_logic.ai.core.execution.UsageCharacteristic;
import com.top_logic.ai.core.execution.UsageSelection;
import com.top_logic.ai.core.execution.UsageSum;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.export.PreloadContext;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.BoundChecker;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;

/**
 * Reads the recorded runs, sessions, questions and usage the agent activity monitor shows.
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
	 * What was consumed in the given period, for each hour and each combination of the given
	 * characteristics.
	 *
	 * <p>
	 * The database sums the {@link UsageRecord}s, so there is no object whose access rights could
	 * decide. The usage counts entirely if the current user may read all records, and not at all
	 * otherwise.
	 * </p>
	 *
	 * @param period
	 *        The period an hour has to start in.
	 * @param usesSecurity
	 *        Whether the rights of the current user decide.
	 * @param characteristics
	 *        What the usage of an hour is told apart by.
	 * @param attributes
	 *        The attributes of {@link UsageRecord} the result is computed from, in addition to the
	 *        hour and the characteristics.
	 */
	static List<UsageSum> usage(ActivityPeriod period, boolean usesSecurity,
			Set<UsageCharacteristic> characteristics, TLStructuredTypePart... attributes) {
		Stream<TLStructuredTypePart> read = Stream.concat(Arrays.stream(attributes),
			characteristics.stream().flatMap(characteristic -> characteristic.attributes().stream()));
		return isUsageReadable(usesSecurity, read)
			? UsageSum.read(UsageSelection.ALL, period.start(), period.end(), characteristics)
			: List.of();
	}

	/**
	 * Whether the current user may read the hour and the given attributes of every
	 * {@link UsageRecord}.
	 */
	private static boolean isUsageReadable(boolean usesSecurity, Stream<TLStructuredTypePart> attributes) {
		if (!usesSecurity) {
			return true;
		}
		Person user = TLContext.currentUser();
		Boolean bypass = BoundChecker.isAllowedBypass(user, SimpleBoundCommandGroup.READ);
		if (bypass != null) {
			return bypass.booleanValue();
		}
		TLClass type = TlAiExecutionFactory.getUsageRecordType();
		ModelAccessRights rights = ModelAccessRights.getInstance();
		if (!rights.getAccessibleTypes(user, SimpleBoundCommandGroup.READ).contains(type)) {
			return false;
		}
		// An attribute with a grant of its own is read by the roles named there alone.
		BoundObject root = BoundHelper.getInstance().getDefaultObject();
		return Stream.concat(Stream.of(TlAiExecutionFactory.getStartOfHourUsageRecordAttr()), attributes)
			.filter(attribute -> rights.hasGrant(type, attribute, SimpleBoundCommandGroup.READ))
			.allMatch(attribute -> AccessManager.getInstance().hasRole(user, root,
				rights.getAllowedRoles(type, attribute, SimpleBoundCommandGroup.READ)));
	}

	/**
	 * What the account of the given usage is called.
	 *
	 * @param usage
	 *        Usage told apart by {@link UsageCharacteristic#ACCOUNT}.
	 * @param usesSecurity
	 *        Whether the account is named only if the current user may discover it.
	 * @return The name of a deleted account is the one it had when the usage was recorded.
	 */
	static String accountLabel(UsageSum usage, boolean usesSecurity) {
		if (usage.account() == null) {
			return usage.accountName() != null ? usage.accountName()
				: Resources.getInstance().getString(I18NConstants.CHART_NO_ACCOUNT);
		}
		Object visible = SearchExpression.discoverable(usage.account(), usesSecurity);
		return visible == null ? Resources.getInstance().getString(I18NConstants.CHART_OTHER_ACCOUNTS)
			: label(visible);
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

	/**
	 * The period spanning all recorded runs and usage the current user may read the time of.
	 *
	 * <p>
	 * The runs are read from both ends until one is found the user may read, for an administrator the
	 * oldest and the newest one.
	 * </p>
	 */
	static ActivityPeriod wholePeriod(boolean usesSecurity) {
		Stream<Date> runs = Stream.of(outermostRun(false, usesSecurity), outermostRun(true, usesSecurity))
			.filter(Objects::nonNull)
			.map(AgentExecution::getStartedAt);
		// The usage of the runs that were deleted.
		List<UsageSum> usage = isUsageReadable(usesSecurity, Stream.empty())
			? UsageSum.read(UsageSelection.ALL, null, null, Set.of())
			: List.of();
		List<Date> times = Stream.concat(runs, usage.stream().map(UsageSum::startOfHour)).sorted().toList();
		return times.isEmpty() ? ActivityPeriod.spanning(null, null)
			: ActivityPeriod.spanning(times.get(0), times.get(times.size() - 1));
	}

	/**
	 * The run started first or last of those the current user may read the time of, <code>null</code>
	 * if there is none.
	 */
	private static AgentExecution outermostRun(boolean last, boolean usesSecurity) {
		TLStructuredTypePart startedAt = TlAiExecutionFactory.getStartedAtAgentExecutionAttr();
		return AttributeOperations.firstInstance(TlAiExecutionFactory.getAgentExecutionType(), startedAt.getName(),
			last, runs -> readable(runs, usesSecurity, startedAt), AgentExecution.class);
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
