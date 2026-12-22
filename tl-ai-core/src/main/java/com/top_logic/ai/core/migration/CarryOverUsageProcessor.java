/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.migration;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TimeZone;

import com.top_logic.ai.core.execution.UsageLedger;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.SessionKind;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.UsagePurpose;
import com.top_logic.ai.core.execution.model.UsageRecord;
import com.top_logic.basic.Log;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.dob.DataObjectException;
import com.top_logic.knowledge.objects.KnowledgeAssociation;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.db2.PersistentObject;
import com.top_logic.knowledge.service.migration.MigrationPostProcessor;
import com.top_logic.knowledge.wrap.AbstractWrapper;
import com.top_logic.knowledge.wrap.list.FastList;
import com.top_logic.knowledge.wrap.list.FastListElement;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;

/**
 * {@link MigrationPostProcessor} that books what the stored {@link AgentExecution runs} consumed as
 * {@link UsageRecord}s, so that budgets, usage limits and the agent activity count what was consumed
 * before the {@link UsageLedger} recorded it.
 *
 * <p>
 * A run is booked in the hour it started, on the owner of its session, for the subject of the
 * session. Runs with the same characteristics in the same hour share a record, as the requests the
 * {@link UsageLedger} records do. The purpose is {@link UsagePurpose#SCRIPT_CLASSIFIER} for a session
 * of the kind {@link SessionKind#SCRIPT_CLASSIFIER}, otherwise {@link UsagePurpose#ANSWER_CLASSIFIER}.
 * A run without a recorded cost adds its tokens only.
 * </p>
 *
 * <p>
 * Only runs that are still stored are seen: configure it before a processor that deletes them.
 * </p>
 *
 * @implNote Operates on the persistency layer only: the model service is not available in a
 *           {@link MigrationPostProcessor}, so types, attributes and classifiers are looked up by
 *           name in their tables. The sessions, owners, subjects and kinds are read with one query
 *           each.
 */
public class CarryOverUsageProcessor implements MigrationPostProcessor {

	/**
	 * What the runs booked in the same record have in common.
	 *
	 * @param hour
	 *        The start of the hour in milliseconds.
	 */
	private record Key(long hour, KnowledgeItem account, KnowledgeItem session, KnowledgeItem subject,
			String agent, String provider, String model, String purpose) {
		// Pure value.
	}

	/** The sums of the runs of a {@link Key}. */
	private static final class Sum {

		long _input;

		long _output;

		long _thinking;

		long _cacheRead;

		long _cacheWrite;

		double _cost;

		/** Whether the given run consumed anything, in which case it is added. */
		boolean add(KnowledgeObject run) {
			long input = number(run, AgentExecution.INPUT_TOKENS_ATTR).longValue();
			long output = number(run, AgentExecution.OUTPUT_TOKENS_ATTR).longValue();
			long thinking = number(run, AgentExecution.THINKING_TOKENS_ATTR).longValue();
			long cacheRead = number(run, AgentExecution.CACHE_READ_TOKENS_ATTR).longValue();
			long cacheWrite = number(run, AgentExecution.CACHE_WRITE_TOKENS_ATTR).longValue();
			double cost = number(run, AgentExecution.COST_ATTR).doubleValue();

			_input += input;
			_output += output;
			_thinking += thinking;
			_cacheRead += cacheRead;
			_cacheWrite += cacheWrite;
			_cost += cost;
			return input + output + cacheRead + cacheWrite > 0 || cost > 0;
		}

		private static Number number(KnowledgeObject run, String attribute) {
			return run.getAttributeValue(attribute) instanceof Number number ? number : Integer.valueOf(0);
		}
	}

	@Override
	public void afterMigration(Log log, KnowledgeBase kb) {
		try {
			carryOver(log, kb);
		} catch (DataObjectException ex) {
			throw new KnowledgeBaseRuntimeException("The usage of the stored agent runs cannot be recorded.", ex);
		}
	}

	private void carryOver(Log log, KnowledgeBase kb) throws DataObjectException {
		Iterator<KnowledgeObject> runs = kb.getAllKnowledgeObjects(AgentExecution.TABLE_NAME).iterator();
		if (!runs.hasNext()) {
			log.info("No agent runs are stored, no usage to carry over.");
			return;
		}

		KnowledgeItem runType = type(kb, AgentExecution.AGENT_EXECUTION_TYPE);
		KnowledgeItem sessionType = type(kb, AgentSession.AGENT_SESSION_TYPE);
		KnowledgeItem recordType = type(kb, UsageRecord.USAGE_RECORD_TYPE);
		Map<KnowledgeItem, KnowledgeItem> sessions = values(kb, runType, AgentExecution.SESSION_ATTR);
		Map<KnowledgeItem, KnowledgeItem> owners = values(kb, sessionType, AgentSession.OWNER_ATTR);
		Map<KnowledgeItem, KnowledgeItem> subjects = values(kb, sessionType, AgentSession.SUBJECT_ATTR);
		Map<KnowledgeItem, KnowledgeItem> kinds = values(kb, sessionType, AgentSession.KIND_ATTR);
		TimeZone zone = systemTimeZone();

		int booked = 0;
		int withoutStart = 0;
		Map<Key, Sum> sums = new LinkedHashMap<>();
		while (runs.hasNext()) {
			KnowledgeObject run = runs.next();
			Sum usage = new Sum();
			if (!usage.add(run)) {
				continue;
			}
			if (!(run.getAttributeValue(AgentExecution.STARTED_AT_ATTR) instanceof Date started)) {
				withoutStart++;
				continue;
			}
			KnowledgeItem session = sessions.get(run);
			Key key = new Key(UsageLedger.startOfHour(started, zone).getTime(), owners.get(session), session,
				subjects.get(session), name(run, AgentExecution.AGENT_NAME_ATTR),
				name(run, AgentExecution.PROVIDER_ATTR), name(run, AgentExecution.MODEL_ATTR),
				purpose(kinds.get(session)));
			sums.computeIfAbsent(key, x -> new Sum()).add(run);
			booked++;
		}

		Map<String, KnowledgeItem> purposes = new HashMap<>();
		KnowledgeItem subjectPart = part(kb, recordType, UsageRecord.SUBJECT_ATTR);
		for (Map.Entry<Key, Sum> entry : sums.entrySet()) {
			Key key = entry.getKey();
			KnowledgeItem purpose = purposes.get(key.purpose());
			if (purpose == null) {
				purpose = classifier(kb, UsagePurpose.TYPE_NAME, key.purpose());
				purposes.put(key.purpose(), purpose);
			}
			KnowledgeObject record = kb.createKnowledgeObject(UsageRecord.TABLE_NAME,
				values(recordType, key, purpose, entry.getValue()).entrySet());
			if (key.subject() != null) {
				KnowledgeAssociation link = kb.createAssociation(record, key.subject(),
					ApplicationObjectUtil.WRAPPER_ATTRIBUTE_ASSOCIATION_UNVERSIONED);
				link.setAttributeValue(ApplicationObjectUtil.META_ATTRIBUTE_ATTR, subjectPart);
			}
		}

		if (withoutStart > 0) {
			log.info("The usage of " + withoutStart
				+ " agent run(s) is not carried over, because their start is not recorded.", Log.WARN);
		}
		log.info("Carried over the usage of " + booked + " agent run(s) to " + sums.size() + " usage record(s).");
	}

	private static Map<String, Object> values(KnowledgeItem recordType, Key key, KnowledgeItem purpose, Sum sum) {
		Map<String, Object> result = new HashMap<>();
		result.put(PersistentObject.TYPE_REF, recordType);
		result.put(UsageRecord.START_OF_HOUR_ATTR, new Date(key.hour()));
		result.put(UsageRecord.ACCOUNT_ATTR, key.account());
		result.put(UsageRecord.ACCOUNT_NAME_ATTR,
			key.account() == null ? null : name(key.account(), AbstractWrapper.NAME_ATTRIBUTE));
		result.put(UsageRecord.SESSION_ATTR, key.session());
		result.put(UsageRecord.AGENT_ATTR, key.agent());
		result.put(UsageRecord.PROVIDER_ATTR, key.provider());
		result.put(UsageRecord.MODEL_ATTR, key.model());
		result.put(UsageRecord.PURPOSE_ATTR, purpose);
		result.put(UsageRecord.INPUT_TOKENS_ATTR, Long.valueOf(sum._input));
		result.put(UsageRecord.OUTPUT_TOKENS_ATTR, Long.valueOf(sum._output));
		result.put(UsageRecord.THINKING_TOKENS_ATTR, Long.valueOf(sum._thinking));
		result.put(UsageRecord.CACHE_READ_TOKENS_ATTR, Long.valueOf(sum._cacheRead));
		result.put(UsageRecord.CACHE_WRITE_TOKENS_ATTR, Long.valueOf(sum._cacheWrite));
		result.put(UsageRecord.COST_ATTR, Double.valueOf(sum._cost));
		return result;
	}

	private static String purpose(KnowledgeItem kind) {
		return kind != null && SessionKind.SCRIPT_CLASSIFIER.equals(name(kind, AbstractWrapper.NAME_ATTRIBUTE))
			? UsagePurpose.SCRIPT_CLASSIFIER
			: UsagePurpose.ANSWER_CLASSIFIER;
	}

	private static String name(KnowledgeItem item, String attribute) {
		return StringServices.nonEmpty((String) item.getAttributeValue(attribute));
	}

	/** The value of the given single-valued reference for each object that has one. */
	private static Map<KnowledgeItem, KnowledgeItem> values(KnowledgeBase kb, KnowledgeItem type, String reference) {
		String links = ApplicationObjectUtil.WRAPPER_ATTRIBUTE_ASSOCIATION_BASE;
		Map<KnowledgeItem, KnowledgeItem> result = new HashMap<>();
		for (KnowledgeAssociation link : kb.search(queryUnresolved(
			filter(
				anyOf(links),
				eqBinary(
					reference(links, ApplicationObjectUtil.META_ATTRIBUTE_ATTR),
					literal(part(kb, type, reference)))),
			KnowledgeAssociation.class))) {
			result.put(link.getSourceObject(), link.getDestinationObject());
		}
		return result;
	}

	private static KnowledgeItem type(KnowledgeBase kb, String name) {
		return find(kb, ApplicationObjectUtil.META_ELEMENT_OBJECT_TYPE,
			ApplicationObjectUtil.META_ELEMENT_MODULE_REF, module(kb), name);
	}

	private static KnowledgeItem part(KnowledgeBase kb, KnowledgeItem type, String name) {
		return find(kb, ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE,
			ApplicationObjectUtil.META_ELEMENT_ATTR, type, name);
	}

	private static KnowledgeItem classifier(KnowledgeBase kb, String enumeration, String name) {
		KnowledgeItem owner = find(kb, FastList.OBJECT_NAME,
			ApplicationObjectUtil.META_ELEMENT_MODULE_REF, module(kb), enumeration);
		return find(kb, FastListElement.OBJECT_NAME, FastListElement.OWNER_ATTRIBUTE, owner, name);
	}

	private static KnowledgeItem module(KnowledgeBase kb) {
		return (KnowledgeItem) kb.getObjectByAttribute(ApplicationObjectUtil.MODULE_OBJECT_TYPE,
			ApplicationObjectUtil.MODULE_NAME_ATTR, TlAiExecutionFactory.TL_AI_EXECUTION_MODULE);
	}

	/** The part of the model with the given name in the given container. */
	private static KnowledgeItem find(KnowledgeBase kb, String table, String containerAttribute,
			KnowledgeItem container, String name) {
		Iterator<KnowledgeItem> matches = kb.getObjectsByAttribute(table,
			new String[] { containerAttribute, AbstractWrapper.NAME_ATTRIBUTE }, new Object[] { container, name });
		if (!matches.hasNext()) {
			throw new KnowledgeBaseRuntimeException("There is no '" + name + "' in the table '" + table
				+ "' of the module '" + TlAiExecutionFactory.TL_AI_EXECUTION_MODULE + "'.");
		}
		return matches.next();
	}

	/** The time zone of the hours, from the configuration while its service is not started. */
	private static TimeZone systemTimeZone() {
		if (TimeZones.Module.INSTANCE.isActive()) {
			return TimeZones.systemTimeZone();
		}
		try {
			return ((TimeZones.Config) ApplicationConfig.getInstance().getServiceConfiguration(TimeZones.class))
				.getSystemTimeZone();
		} catch (ConfigurationException ex) {
			throw new KnowledgeBaseRuntimeException("The time zone of the application cannot be determined.", ex);
		}
	}

}
