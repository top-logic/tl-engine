/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import jakarta.servlet.http.HttpServletResponse;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ReflectionUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.util.ResKey;
import com.top_logic.dob.identifier.DefaultObjectKey;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.cache.ElementModelCacheService;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.Branch;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.servlet.EventStreamWriter;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.impl.ComputationFailure;
import com.top_logic.service.openapi.server.impl.ServiceRequest;
import com.top_logic.service.openapi.server.stream.EventStreams.Intervals;
import com.top_logic.service.openapi.server.stream.StreamClient.Received;
import com.top_logic.service.openapi.server.stream.StreamPosition.ChangePosition;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test case for {@link EventStream}, {@link EventStreamMethod} and {@link EventStreams}.
 */
@SuppressWarnings("javadoc")
public class TestEventStream extends BasicTestCase {

	private static final String TASK = "TestEventStream:Task";

	private static final String CHANGES = "task";

	private static final String DATES = "due";

	private static final String PREFIX = "prefix";

	/** Kind and name of the task. */
	private static final String CHANGE_CONTENT = "task -> change -> {"
		+ "name = $task.get(`TestEventStream:Task#name`);"
		+ "$prefix == null || $name.stringStartsWith($prefix) ? $change.instanceOf(`tl.changelog:Creation`) ? '+' + $name"
		+ " : $change.instanceOf(`tl.changelog:Deletion`) ? '-' + $name : '*' + $name : null }";

	private static final String TASKS = "all(`TestEventStream:Task`)";

	private static final String DUE = "task -> $task.get(`TestEventStream:Task#due`)";

	private static final String DUE_CONTENT = "task -> '!' + $task.get(`TestEventStream:Task#name`)";

	/** Nothing happens without a reason. */
	private static final Intervals LAZY = new Intervals(3_600_000, 3_600_000, 3_600_000, 3_600_000);

	private final List<EventStreams> _allStreams = new ArrayList<>();

	private final List<StreamClient> _clients = new ArrayList<>();

	private final List<TLObject> _created = new ArrayList<>();

	private EventStreams _streams;

	private Person _reader;

	private Person _keeper;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_streams = streams(LAZY);
		commit(() -> {
			_reader = TestPerson.createPerson("eventStreamReader");
			_keeper = TestPerson.createPerson("eventStreamKeeper");
		});
	}

	@Override
	protected void tearDown() throws Exception {
		_clients.forEach(client -> client.setBlocked(false));
		_allStreams.forEach(EventStreams::shutDown);
		for (EventStreams streams : _allStreams) {
			assertEquals("A slot is not released.", 0, streams.size());
		}
		commit(() -> {
			_created.stream().filter(TLObject::tValid).forEach(TLObject::tDelete);
			((KnowledgeItem) _reader.tHandle()).delete();
			((KnowledgeItem) _keeper.tHandle()).delete();
		});
		super.tearDown();
	}

	public void testCreateChangeDelete() throws Exception {
		StreamClient client = open(changes());
		TLObject task = newTask("a");
		assertEquals(List.of("\"+a\""), data(client.awaitEvents(1)));
		commit(() -> task.tUpdateByName("name", "b"));
		assertEquals(List.of("\"+a\"", "\"*b\""), data(client.awaitEvents(2)));
		commit(task::tDelete);
		List<Received> events = client.awaitEvents(3);
		assertEquals(List.of("\"+a\"", "\"*b\"", "\"-b\""), data(events));
		assertEquals(Set.of(CHANGES), names(events));
	}

	/** Only the configured kinds and types, including the specializations of the types. */
	public void testKindsAndTypes() throws Exception {
		EventStreamMethodBuilder.Config config = changes();
		((ChangeEventSource.Config) config.getSources().get(0)).setKinds(List.of(ChangeKind.CHANGED));
		StreamClient client = open(config);
		TLObject special = newObject("SpecialTask", "special");
		TLObject other = newObject("Unobserved", "other");
		commit(() -> other.tUpdateByName("name", "x"));
		commit(() -> special.tUpdateByName("name", "s"));
		TLObject last = newTask("last");
		commit(last::tDelete);
		commit(() -> special.tUpdateByName("name", "t"));
		assertEquals(List.of("\"*s\"", "\"*t\""), data(client.awaitEvents(2)));
	}

	/** No event for an empty result, the parameters are available. */
	public void testFilter() throws Exception {
		StreamClient client = open(_streams, changes(), null, Map.of(PREFIX, "b"), new StreamClient());
		newTask("a1");
		newTask("b1");
		newTask("a2");
		newTask("b2");
		assertEquals(List.of("\"+b1\"", "\"+b2\""), data(client.awaitEvents(2)));
	}

	/** Structured content is sent as JSON in a single line. */
	public void testContentIsJson() throws Exception {
		StreamClient client = open(config(
			changeSource("task -> change -> {'name': $task.get(`TestEventStream:Task#name`), 'n': 1}")));
		newTask("a\r\nevent: x\n\nid: 1");
		assertEquals(List.of("{\"name\":\"a\\r\\nevent: x\\n\\nid: 1\",\"n\":1}"), data(client.awaitEvents(1)));
	}

	/** Many changes in one commit are delivered completely, more than a step processes. */
	public void testLargeCommit() throws Exception {
		StreamClient client = open(changes());
		Set<String> expected = new HashSet<>();
		commit(() -> {
			for (int n = 0; n < 120; n++) {
				createTask("Task", "n" + n);
				expected.add("\"+n" + n + "\"");
			}
		});
		List<Received> events = client.awaitEvents(120);
		assertEquals(120, events.size());
		assertEquals(expected, new HashSet<>(data(events)));
		assertEquals(120, events.stream().map(Received::id).distinct().count());
	}

	public void testDateReached() throws Exception {
		StreamClient client = open(dates());
		newTask("past", new Date(System.currentTimeMillis() - 1000));
		newTask("soon", in(400));
		newTask("never", null);
		TLObject later = newTask("later", in(3_600_000));
		assertEquals(List.of("\"!past\"", "\"!soon\""), data(client.awaitEvents(2)));

		commit(() -> later.tUpdateByName("due", in(300)));
		List<Received> events = client.awaitEvents(3);
		assertEquals("\"!later\"", events.get(2).data());
		assertEquals(Set.of(DATES), names(events));
	}

	/** No event for a date that is moved away before it is reached. */
	public void testDateDropped() throws Exception {
		StreamClient client = open(dates());
		TLObject dropped = newTask("dropped", in(1500));
		commit(() -> dropped.tUpdateByName("due", null));
		newTask("kept", in(2000));
		assertEquals(List.of("\"!kept\""), data(client.awaitEvents(1)));
	}

	/** A date that was reached before the client has connected is no event. */
	public void testOldDatesAreNoEvents() throws Exception {
		newTask("old", new Date(System.currentTimeMillis() - 1000));
		StreamClient client = open(dates());
		newTask("next", in(200));
		assertEquals(List.of("\"!next\""), data(client.awaitEvents(1)));
	}

	/**
	 * After each single event, also in the middle of a commit and between changes and dates, a client
	 * can continue without gap and without duplicate.
	 */
	public void testResume() throws Exception {
		EventStreamMethodBuilder.Config config = changesAndDates();
		config.getSources().add(source(TypedConfiguration.newConfigItem(ChangeEventSource.Config.class), "second",
			"task -> change -> $task.get(`TestEventStream:Task#name`)"));
		StreamClient client = open(config);
		String start = client.position();
		client.disconnect();

		Date past = new Date(System.currentTimeMillis());
		commit(() -> {
			for (int n = 0; n < 3; n++) {
				createTask("Task", "a" + n).tUpdateByName("due", past);
			}
		});
		TLObject last = newTask("b", past);
		commit(() -> last.tUpdateByName("name", "c"));

		// 3 + 1 + 1 changes in 2 sources, 4 dates.
		int count = 14;
		List<Received> all = open(_streams, config, null, Map.of(), new StreamClient().lastEventId(start)).awaitEvents(count);
		assertEquals(count, all.size());
		assertEquals("A duplicate.", count, all.stream().map(e -> e.name() + e.data()).distinct().count());
		TLObject marker = newTask("marker");
		for (int n = 0; n < count; n++) {
			StreamClient resumed =
				open(_streams, config, null, Map.of(), new StreamClient().lastEventId(all.get(n).id()));
			List<Received> rest = resumed.awaitEvents(count - n - 1 + 2);
			assertEquals("After event " + n, withoutMarker(all.subList(n + 1, count)), withoutMarker(rest));
			assertEquals(2, rest.size() - withoutMarker(rest).size());
			resumed.disconnect();
		}
		assertTrue(marker.tValid());
	}

	private static List<String> withoutMarker(List<Received> events) {
		return events.stream().map(e -> e.name() + ":" + e.data()).filter(text -> !text.contains("marker")).toList();
	}

	/** After a restart of the server, the client gets what it has missed. */
	public void testResumeAfterRestart() throws Exception {
		StreamClient client = open(changesAndDates());
		newTask("a");
		client.awaitEvents(1);
		String position = client.position();
		_streams.shutDown();
		client.awaitCompleted();
		newTask("b", new Date());

		StreamClient resumed =
			open(streams(LAZY), changesAndDates(), null, Map.of(), new StreamClient().lastEventId(position));
		assertEquals(List.of("\"+b\"", "\"!b\""), data(resumed.awaitEvents(2)));
	}

	/** The identifiers do not tell anything about an object without event. */
	public void testPositionDisclosesNothing() throws Exception {
		EventStreamMethodBuilder.Config config = config(
			changeSource("task -> change -> { name = $task.get(`TestEventStream:Task#name`);"
				+ " $name == 'filtered' ? null : $name }"),
			source(dateSource(), DATES, "task -> { name = $task.get(`TestEventStream:Task#name`);"
				+ " $name == 'filtered' ? null : '!' + $name }"));
		EventStreams streams = streams(new Intervals(1, 3_600_000, 3_600_000, 3_600_000));
		StreamClient client = open(streams, config, _reader, Map.of(), new StreamClient());
		// Each sign of life is followed by a step, the work of the beginning needs fewer ones.
		client.awaitReceived(10);

		Date past = new Date(System.currentTimeMillis() - 1000);
		Set<ObjectKey> visible = new HashSet<>();
		visible.add(newTask("a", past, _reader).tId());
		client.awaitEvents(2);
		ChangePosition before = decode(client.awaitReceived(client.received().size() + 10).getLast()).changes();

		for (int n = 0; n < 5; n++) {
			newTask("hidden", past);
			newTask("filtered", past, _reader);
			assertEquals("The position does not tell that something has changed.", before,
				decode(client.awaitReceived(client.received().size() + 5).getLast()).changes());
		}
		visible.add(newTask("b", past, _reader).tId());
		client.awaitEvents(4);
		List<Received> all = client.awaitReceived(client.received().size() + 5);
		client.disconnect();
		assertEquals(List.of("\"a\"", "\"!a\"", "\"b\"", "\"!b\""), data(events(all)));

		List<StreamPosition> dates =
			events(all).stream().filter(event -> event.data().contains("!")).map(TestEventStream::decode).toList();
		assertEquals("The position does not tell that something else was due.",
			dates.get(0).run().target(), dates.get(1).dates());

		Set<StreamPosition> resumed = new HashSet<>();
		for (int n = 0; n < all.size(); n++) {
			StreamPosition position = decode(all.get(n));
			assertDisclosed(visible, position.changes().object());
			assertDisclosed(visible, position.run() == null ? null : position.run().object());
			if (resumed.add(position.at(0))) {
				StreamClient next =
					open(_streams, config, _reader, Map.of(), new StreamClient().lastEventId(all.get(n).id()));
				List<String> expected = new ArrayList<>(data(events(all.subList(n + 1, all.size()))));
				TLObject end = newTask("end", null, _reader);
				expected.add("\"end\"");
				// Changes and dates are independent of each other, only their own order is fixed.
				List<String> actual = data(next.awaitEvents(expected.size()));
				assertEquals("After " + position, changesFirst(expected), changesFirst(actual));
				next.disconnect();
				commit(end::tDelete);
			}
		}
	}

	/** At fixed times, the position moves on also without event. */
	public void testPositionMovesOnRefresh() throws Exception {
		EventStreams streams = streams(new Intervals(5, 3_600_000, 20, 3_600_000));
		StreamClient client = open(streams, changesAndDates(), _reader, Map.of(), new StreamClient());
		newTask("hidden", new Date());
		long revision = HistoryUtils.getLastRevision().getCommitNumber();
		client.awaitPosition(received -> decode(received).oldestRevision() >= revision);
		assertEquals(List.of(), client.data());
	}

	/** A long history is continued at the ends of its sections, also without event. */
	public void testPositionMovesInLongHistory() throws Exception {
		StreamClient client = open(_streams, changes(), _reader, Map.of(), new StreamClient());
		String start = client.position();
		client.disconnect();
		TLObject task = newTask("hidden");
		for (int n = 0; n < 210; n++) {
			String name = "hidden" + n;
			commit(() -> task.tUpdateByName("name", name));
		}
		newTask("end", null, _reader);

		EventStreams streams = streams(new Intervals(1, 3_600_000, 3_600_000, 3_600_000));
		StreamClient resumed =
			open(streams, changes(), _reader, Map.of(), new StreamClient().lastEventId(start));
		assertEquals(List.of("\"+end\""), data(resumed.awaitEvents(1)));
		long first = decode(start).changes().revision();
		Set<Long> sections = new HashSet<>();
		for (Received received : resumed.received()) {
			ChangePosition changes = decode(received).changes();
			if (received.name() == null && changes.object() == null && changes.revision() != first) {
				sections.add(changes.revision() % 100);
			}
			if (received.name() != null) {
				break;
			}
		}
		assertEquals(Set.of(99L), sections);
	}

	private static List<String> changesFirst(List<String> data) {
		return data.stream().sorted(Comparator.comparing(text -> text.startsWith("\"!"))).toList();
	}

	private static StreamPosition decode(Received received) {
		return decode(received.id());
	}

	private static StreamPosition decode(String id) {
		StreamPosition result = StreamPosition.decode(id, PersistencyLayer.getKnowledgeBase().getMORepository());
		assertNotNull(id, result);
		return result;
	}

	private static List<Received> events(List<Received> received) {
		return received.stream().filter(event -> event.name() != null).toList();
	}

	private static void assertDisclosed(Set<ObjectKey> visible, ObjectKey object) {
		assertTrue("There was no event about " + object, object == null || visible.contains(object));
	}

	/** Positions that cannot be continued lead to the event that lets the client load its data. */
	public void testReset() throws Exception {
		StreamClient first = open(changesAndDates());
		newTask("a");
		String valid = first.awaitEvents(1).get(0).id();
		String[] parts = valid.split("\\.", -1);

		List<String> invalid = new ArrayList<>(List.of("x", "1", valid + ".1", valid.substring(2), "2" + valid.substring(1),
"1".repeat(100_000), valid.replace('.', '-')));
		// Unknown object table, unknown source.
		invalid.add(replace(parts, 3, "eHh4eHg"));
		invalid.add(replace(parts, 4, "eHh4eHg"));
		// Revision and time in the future.
		invalid.add(replace(parts, 2, "999999999999999999"));
		invalid.add(replace(parts, 1, "999999999999999999"));
		invalid.add(replace(parts, 5, "999999999999999999"));
		invalid.add(replace(parts, 6, "999999999999999999"));
		// Too old.
		invalid.add(replace(parts, 1, "1"));
		invalid.add(replace(parts, 2, "0"));
		invalid.add(replace(parts, 5, "1"));
		invalid.add(replace(parts, 6, "0"));
		for (String position : invalid) {
			assertReset(_streams, position);
		}

		EventStreams late = streams(LAZY, Clock.offset(Clock.systemUTC(), Duration.ofHours(25)));
		assertReset(late, valid);
		EventStreams soon = streams(LAZY, Clock.offset(Clock.systemUTC(), Duration.ofHours(23)));
		StreamClient resumed =
			open(soon, changesAndDates(), null, Map.of(), new StreamClient().lastEventId(valid));
		newTask("b");
		assertEquals("\"+b\"", resumed.awaitEvents(1).get(0).data());
	}

	private static String replace(String[] parts, int index, String value) {
		String[] result = parts.clone();
		result[index] = value;
		return String.join(".", result);
	}

	private void assertReset(EventStreams streams, String position) throws Exception {
		StreamClient client =
			open(streams, changesAndDates(), null, Map.of(), new StreamClient().lastEventId(position));
		Received reset = client.received().get(0);
		assertEquals("For " + position, EventStreamMethod.RESET_EVENT, reset.name());
		assertEquals(EventStreamMethod.RESET_DATA, reset.data());

		// The new position is valid.
		StreamClient resumed =
			open(streams, changesAndDates(), null, Map.of(), new StreamClient().lastEventId(reset.id()));
		assertNull(resumed.received().get(0).name());
		client.disconnect();
		resumed.disconnect();
	}

	/** The rights of the account decide about each event, also for a deleted object. */
	public void testRights() throws Exception {
		StreamClient reader = open(_streams, changesAndDates(), _reader, Map.of(), new StreamClient());
		StreamClient keeper = open(_streams, changesAndDates(), _keeper, Map.of(), new StreamClient());
		TLObject hidden = newTask("hidden", new Date());
		TLObject forReader = newTask("reader", new Date(), _reader);
		waitFor(reader, "+reader");
		TLObject followed = newTask("followed");
		commit(() -> followed.tUpdateByName("follower", _reader));
		TLObject forBoth = newTask("both", new Date(), _reader, _keeper);
		commit(() -> {
			hidden.tDelete();
			forReader.tDelete();
			followed.tDelete();
			forBoth.tUpdateByName("name", "all");
		});
		newTask("end", null, _reader, _keeper);

		Set<String> changes = changeData(reader, "+end");
		// Whether the creation is visible, depends on whether it is processed before the follower is set.
		changes.remove("+followed");
		changes.remove("*followed");
		assertEquals("A role only holds for a deleted object, if its rule is evaluated for historic versions.",
			Set.of("+reader", "-followed", "+both", "*all", "+end"), changes);
		assertEquals(Set.of("+both", "*all", "+end"), changeData(keeper, "+end"));
		for (StreamClient client : List.of(reader, keeper)) {
			assertFalse(client.data().toString(), client.data().toString().contains("hidden"));
		}
	}

	private static void waitFor(StreamClient client, String data) {
		changeData(client, data);
	}

	private static Set<String> changeData(StreamClient client, String last) {
		int count = 1;
		while (true) {
			List<String> data = data(client.awaitEvents(count));
			if (data.contains('"' + last + '"')) {
				Set<String> result = new HashSet<>();
				data.stream().map(text -> text.substring(1, text.length() - 1)).filter(text -> !text.startsWith("!"))
					.forEach(result::add);
				return result;
			}
			count = data.size() + 1;
		}
	}

	/** Dates of objects the account may not read are no events. */
	public void testRightsOfDates() throws Exception {
		StreamClient reader = open(_streams, dates(), _reader, Map.of(), new StreamClient());
		newTask("hidden", new Date());
		newTask("visible", in(300), _reader);
		assertEquals(List.of("\"!visible\""), data(reader.awaitEvents(1)));
	}

	/** Rights that are granted or withdrawn apply to the open stream. */
	public void testChangedRights() throws Exception {
		StreamClient reader = open(_streams, changes(), _reader, Map.of(), new StreamClient());
		TLObject task = newTask("a");
		commit(() -> task.tUpdateByName("readers", Set.of(_reader)));
		commit(() -> task.tUpdateByName("name", "b"));
		waitFor(reader, "*b");
		TLObject other = newTask("other", null, _reader);
		waitFor(reader, "+other");
		commit(() -> task.tUpdateByName("readers", Set.of()));
		commit(() -> task.tUpdateByName("name", "secret"));
		commit(() -> other.tUpdateByName("name", "end"));
		changeData(reader, "*end");
		assertFalse(reader.data().toString().contains("secret"));
	}

	/** The change of an attribute the account may not read is no event. */
	public void testUnreadableAttribute() throws Exception {
		EventStreamMethodBuilder.Config config =
			config(changeSource("task -> change -> $change.instanceOf(`tl.changelog:Update`) ?"
				+ " $change.get(`tl.changelog:Update#modifications`).map(m -> $m.get(`tl.changelog:Modification#part`).get(`tl.model:TLNamedPart#name`)).sort() : null"));
		StreamClient reader = open(_streams, config, _reader, Map.of(), new StreamClient());
		StreamClient keeper = open(_streams, config, _keeper, Map.of(), new StreamClient());
		TLObject task = newTask("a", null, _reader, _keeper);
		commit(() -> task.tUpdateByName("keeper", _keeper));
		commit(() -> task.tUpdateByName("secret", "x"));
		commit(() -> {
			task.tUpdateByName("secret", "y");
			task.tUpdateByName("name", "b");
		});
		assertEquals(List.of("[\"keeper\"]", "[\"name\"]"), data(reader.awaitEvents(2)));
		assertEquals(List.of("[\"keeper\"]", "[\"secret\"]", "[\"name\",\"secret\"]"), data(keeper.awaitEvents(3)));
	}

	/** Without security, everything is sent. */
	public void testWithoutSecurity() throws Exception {
		EventStreamMethodBuilder.Config config = changesAndDates();
		config.setWithoutSecurity(true);
		StreamClient client = open(_streams, config, _reader, Map.of(), new StreamClient());
		newTask("a", new Date());
		assertEquals(List.of("\"+a\"", "\"!a\""), data(client.awaitEvents(2)));
	}

	/** Changes of another cluster node are delivered as soon as they arrive. */
	public void testOtherNode() throws Exception {
		TLObject task = newTask("a", in(3_600_000));
		StreamClient client = open(changesAndDates());
		DBKnowledgeBase node2 = openNode2();
		try {
			onNode2(node2, task, "b", new Date());
			assertEquals(0, client.events().size());
			PersistencyLayer.getKnowledgeBase().refetch();
			assertEquals(List.of("\"*b\"", "\"!b\""), data(client.awaitEvents(2)));
		} finally {
			node2.shutDown();
		}
	}

	/** A client can continue on another cluster node that does not know the last commits yet. */
	public void testResumeOnOtherNode() throws Exception {
		TLObject task = newTask("a");
		String[] position = open(changes()).position().split("\\.", -1);
		DBKnowledgeBase node2 = openNode2();
		try {
			onNode2(node2, task, "b", null);
			// The client has received everything up to this commit from the other node.
			String received = replace(position, 2, Long.toString(Long.parseLong(position[2]) + 1));
			StreamClient client =
				open(_streams, changes(), null, Map.of(), new StreamClient().lastEventId(received));
			onNode2(node2, task, "c", null);
			PersistencyLayer.getKnowledgeBase().refetch();
			assertEquals(List.of("\"*c\""), data(client.awaitEvents(1)));
		} finally {
			node2.shutDown();
		}
	}

	/** Accesses the same database as another cluster node. */
	private static DBKnowledgeBase openNode2() {
		DBKnowledgeBase result = new DBKnowledgeBase();
		result.initialize(new AssertProtocol(), PersistencyLayer.getKnowledgeBase().getConfiguration());
		result.startup(new AssertProtocol());
		return result;
	}

	private static void onNode2(DBKnowledgeBase node2, TLObject task, String name, Date due) throws Exception {
		ObjectKey key = task.tId();
		Branch before = HistoryUtils.setContextBranch(node2.getTrunk());
		try {
			node2.refetch();
			node2.getHistoryManager().updateSessionRevision();
			try (Transaction tx = node2.beginTransaction(ResKey.text("Test"))) {
				KnowledgeItem item = node2.resolveObjectKey(new DefaultObjectKey(key.getBranchContext(),
					key.getHistoryContext(), node2.getMORepository().getType(key.getObjectType().getName()),
					key.getObjectName()));
				item.setAttributeValue("name", name);
				item.setAttributeValue("due", due);
				tx.commit();
			}
		} finally {
			HistoryUtils.setContextBranch(before);
		}
	}

	/** A failing script is logged with the object and does not end the stream. */
	public void testScriptError() throws Exception {
		StreamClient client = open(config(changeSource(
			"task -> change -> $task.get(`TestEventStream:Task#name`) == 'bad' ? throw('Broken.') : $task.get(`TestEventStream:Task#name`)")));
		AssertNoErrorLogListener log = new AssertNoErrorLogListener(false);
		try {
			TLObject bad = newTask("bad");
			newTask("good");
			assertEquals(List.of("\"good\""), data(client.awaitEvents(1)));
			List<String> errors = log.getLogEntries().stream().map(Object::toString).toList();
			assertEquals(errors.toString(), 1, errors.size());
			assertTrue(errors.toString(), errors.get(0).contains(bad.tId().toString()));
			assertTrue(errors.toString(), errors.get(0).contains("/events"));
		} finally {
			log.deactivate();
		}
	}

	/** An unexpected failure ends neither the stream nor skips an event. */
	public void testRetryAfterFailure() throws Exception {
		AtomicReference<RuntimeException> failure = new AtomicReference<>();
		EventStreams streams = track(new EventStreams(10, 10, Clock.systemUTC(), new Intervals(3_600_000, 3_600_000, 3_600_000, 50)) {
			@Override
			Clock clock() {
				RuntimeException ex = failure.getAndSet(null);
				if (ex != null) {
					throw ex;
				}
				return super.clock();
			}
		});
		StreamClient client = open(streams, changes(), null, Map.of(), new StreamClient());
		AssertNoErrorLogListener log = new AssertNoErrorLogListener(false);
		try {
			// Fails at the first look at the clock after the wake-up, i.e. before the change is read.
			failure.set(new IllegalStateException("Test"));
			newTask("a");
			assertEquals(List.of("\"+a\""), data(client.awaitEvents(1)));
			assertEquals(1, log.getLogEntries().size());
		} finally {
			log.deactivate();
		}
	}

	public void testHeartbeat() throws Exception {
		EventStreams streams = streams(new Intervals(20, 3_600_000, 3_600_000, 3_600_000));
		StreamClient client = open(streams, changes(), null, Map.of(), new StreamClient());
		List<Received> received = client.awaitReceived(4);
		assertEquals(0, client.events().size());
		assertTrue(received.stream().map(Received::id).distinct().count() > 1);

		// The position of a heartbeat can be continued.
		client.disconnect();
		client.awaitCompleted();
		newTask("missed");
		StreamClient resumed =
			open(streams, changes(), null, Map.of(), new StreamClient().lastEventId(client.position()));
		assertEquals(List.of("\"+missed\""), data(resumed.awaitEvents(1)));
	}

	/** The stream ends, when the check of the credentials fails. */
	public void testLoginInvalid() throws Exception {
		AtomicReference<Person> account = new AtomicReference<>(_reader);
		assertEndsAfter(new StreamClient(), () -> {
			Person result = account.get();
			if (result == null) {
				throw new AuthenticationFailure(com.top_logic.base.accesscontrol.I18NConstants.ERROR_ACCOUNT_LOCKED);
			}
			return result;
		}, () -> account.set(null));
	}

	/** The stream ends, when the credentials belong to another account. */
	public void testOtherAccount() throws Exception {
		AtomicReference<Person> account = new AtomicReference<>(_reader);
		assertEndsAfter(new StreamClient(), account::get, () -> account.set(_keeper));
	}

	/** The stream ends, when the check of the credentials is impossible. */
	public void testLoginCheckFails() throws Exception {
		AtomicReference<RuntimeException> failure = new AtomicReference<>();
		assertEndsAfter(new StreamClient(), () -> {
			if (failure.get() != null) {
				throw failure.get();
			}
			return _reader;
		}, () -> failure.set(new IllegalStateException("Test")));
	}

	private void assertEndsAfter(StreamClient client, ServiceRequest.Authentication authentication, Runnable change)
			throws Exception {
		EventStreams streams = streams(new Intervals(3_600_000, 20, 3_600_000, 3_600_000));
		_clients.add(client);
		method(changes(), streams).handle(new ServiceRequest(client.request(), authentication), Map.of(),
			client.response());
		client.awaitOpen();
		TLObject task = newTask("a", null, _reader);
		client.awaitEvents(1);
		assertFalse(client.isCompleted());
		change.run();
		client.awaitCompleted();
		commit(() -> task.tUpdateByName("name", "b"));
		assertEquals(1, client.events().size());
	}

	/** The number of streams is limited, also for a single account. */
	public void testLimits() throws Exception {
		EventStreams streams = track(new EventStreams(4, 2, Clock.systemUTC(), LAZY));
		StreamClient first = open(streams, changes(), _reader, Map.of(), new StreamClient());
		open(streams, changes(), _reader, Map.of(), new StreamClient());
		assertRefused(429, streams, _reader);
		open(streams, changes(), _keeper, Map.of(), new StreamClient());
		open(streams, changes(), null, Map.of(), new StreamClient());
		assertRefused(HttpServletResponse.SC_SERVICE_UNAVAILABLE, streams, _keeper);
		assertRefused(HttpServletResponse.SC_SERVICE_UNAVAILABLE, streams, null);

		// The end of a stream allows another one.
		first.failRequest(new IOException("Connection reset"));
		awaitSize(streams, 3);
		open(streams, changes(), _reader, Map.of(), new StreamClient());
		assertRefused(HttpServletResponse.SC_SERVICE_UNAVAILABLE, streams, null);
	}

	public void testNoStreamsAllowed() throws Exception {
		assertRefused(HttpServletResponse.SC_SERVICE_UNAVAILABLE, track(new EventStreams(0, 20)), null);
	}

	private void assertRefused(int status, EventStreams streams, Person account) throws Exception {
		StreamClient client = new StreamClient();
		try {
			method(changes(), streams).handle(new ServiceRequest(client.request(), () -> account), Map.of(),
				client.response());
			fail("Expected status " + status);
		} catch (ComputationFailure ex) {
			assertEquals(status, ex.getStatus());
		}
		assertNotNull(client.response().getHeader("Retry-After"));
		assertFalse(client.isStarted());
	}

	/** A failure before the stream has started releases its slot. */
	public void testFailedStart() throws Exception {
		StreamClient client = new StreamClient();
		client.failStart();
		try {
			open(_streams, changes(), null, Map.of(), client);
			fail("Must fail.");
		} catch (IllegalStateException ex) {
			assertEquals(0, _streams.size());
		}
	}

	/** A client that is gone is noticed with the next write, without error in the log. */
	public void testDisconnect() throws Exception {
		StreamClient client = open(changesAndDates());
		AssertNoErrorLogListener log = new AssertNoErrorLogListener(true);
		try {
			client.disconnect();
			newTask("a");
			client.awaitCompleted();
			awaitSize(_streams, 0);
			log.assertNoErrorLogged("Disconnect is no error.");
		} finally {
			log.deactivate();
		}
	}

	/** The end of the request that the web server reports ends the stream. */
	public void testRequestFailed() throws Exception {
		StreamClient client = open(changesAndDates());
		client.failRequest(new IOException("Connection reset"));
		client.awaitCompleted();
		awaitSize(_streams, 0);
	}

	/** After its end, a stream observes nothing and has no timer. */
	public void testReleased() throws Exception {
		ScheduledThreadPoolExecutor timers = new ScheduledThreadPoolExecutor(1);
		timers.setRemoveOnCancelPolicy(true);
		try {
			EventStreams streams = track(new EventStreams(1, 1, Clock.systemUTC(), LAZY) {
				@Override
				ScheduledExecutorService timers() {
					return timers;
				}
			});
			int listeners = updateListeners().size();
			StreamClient client = open(streams, changesAndDates(), null, Map.of(), new StreamClient());
			newTask("a");
			client.awaitEvents(1);
			assertEquals(listeners + 2, updateListeners().size());
			// The next date and the regular check.
			assertEquals(2, timers.getQueue().size());
			EventStream stream = streams.getStreams().get(0);

			client.disconnect();
			newTask("b");
			awaitSize(streams, 0);
			assertEquals(listeners, updateListeners().size());
			assertEquals(0, timers.getQueue().size());
			assertEquals(List.of(), streams.getStreams());

			// Has no effect any more.
			stream.wake();
			stream.end();
			assertEquals(0, streams.size());
		} finally {
			timers.shutdownNow();
		}
	}

	private static Collection<?> updateListeners() {
		return ReflectionUtils.getValue(PersistencyLayer.getKnowledgeBase(), "updateListeners", Collection.class);
	}

	/** At shutdown, all streams end and no other one starts. */
	public void testShutDown() throws Exception {
		EventStreams streams = streams(LAZY);
		List<StreamClient> clients = new ArrayList<>();
		for (int n = 0; n < 5; n++) {
			clients.add(open(streams, changesAndDates(), null, Map.of(), new StreamClient()));
		}
		streams.shutDown();
		for (StreamClient client : clients) {
			assertTrue(client.isCompleted());
		}
		assertEquals(0, streams.size());
		assertRefused(HttpServletResponse.SC_SERVICE_UNAVAILABLE, streams, null);
	}

	/** A client that does not read holds up neither a commit nor another client. */
	public void testBlockedClient() throws Exception {
		EventStreams streams = track(new EventStreams(3, 3, Clock.systemUTC(), LAZY));
		StreamClient blocked1 = open(streams, changesAndDates(), null, Map.of(), new StreamClient());
		StreamClient blocked2 = open(streams, changesAndDates(), null, Map.of(), new StreamClient());
		StreamClient reading = open(streams, changesAndDates(), null, Map.of(), new StreamClient());
		blocked1.setBlocked(true);
		blocked2.setBlocked(true);
		newTask("a");
		blocked1.awaitWriteBlocked();
		blocked2.awaitWriteBlocked();
		newTask("b", in(200));
		assertEquals(List.of("\"+a\"", "\"+b\"", "\"!b\""), data(reading.awaitEvents(3)));
		assertEquals(0, blocked1.events().size());

		// Nothing is lost, when the client continues.
		blocked1.setBlocked(false);
		assertEquals(List.of("\"+a\"", "\"+b\"", "\"!b\""), data(blocked1.awaitEvents(3)));
	}

	/** Many commits by several threads arrive completely and in the order of the commits. */
	public void testConcurrentCommits() throws Exception {
		StreamClient client = open(changes());
		int threads = 4;
		int commits = 25;
		parallelTest(threads, id -> () -> {
			for (int n = 0; n < commits; n++) {
				newTask(id + "-" + n);
			}
		});
		List<Received> events = client.awaitEvents(threads * commits);
		assertEquals(threads * commits, events.size());
		assertEquals(threads * commits, new HashSet<>(data(events)).size());
		long last = 0;
		for (Received event : events) {
			long revision = Long.parseLong(event.id().split("\\.", -1)[2]);
			assertTrue(revision >= last);
			last = revision;
		}
	}

	/** Header of the response. */
	public void testHeaders() throws Exception {
		StreamClient client = open(changes());
		assertEquals(EventStreamWriter.CONTENT_TYPE, client.response().getContentType());
		assertEquals("no", client.response().getHeader("X-Accel-Buffering"));
	}

	public void testInvalidConfiguration() throws Exception {
		assertInvalid(I18NConstants.ERROR_INVALID_EVENT_NAME__PATH_NAME.getKey(), null,
			config -> config.getSources().get(0).setName(EventStreamMethod.RESET_EVENT));
		assertInvalid(I18NConstants.ERROR_REPLAY_DURATION_TOO_SHORT__PATH.getKey(), null,
			config -> config.setReplayDuration(1000));
		assertInvalid(I18NConstants.ERROR_INVALID_EVENT_SOURCE__PATH_NAME.getKey(),
			I18NConstants.ERROR_NO_HISTORY__TYPE_TABLES.getKey(),
			config -> ((ChangeEventSource.Config) config.getSources().get(0))
				.setTypes(List.of(TLModelPartRef.ref("TestEventStream:WithoutHistory"))));
		assertInvalid(I18NConstants.ERROR_INVALID_EVENT_SOURCE__PATH_NAME.getKey(),
			I18NConstants.ERROR_NO_OBJECT_TYPE__TYPE.getKey(),
			config -> ((ChangeEventSource.Config) config.getSources().get(0))
				.setTypes(List.of(TLModelPartRef.ref("tl.core:String"))));
		assertInvalid(I18NConstants.ERROR_INVALID_EVENT_SOURCE__PATH_NAME.getKey(),
			I18NConstants.ERROR_NO_HISTORY__TYPE_TABLES.getKey(),
			config -> ((DueDateEventSource.Config) config.getSources().get(1))
				.setObjects(expr("all(`TestEventStream:WithoutHistory`)")));
	}

	private void assertInvalid(String expected, String cause,
			Consumer<EventStreamMethodBuilder.Config> change) {
		EventStreamMethodBuilder.Config config = changesAndDates();
		change.accept(config);
		try {
			method(config, _streams);
			fail("Expected " + expected);
		} catch (TopLogicException ex) {
			assertEquals(expected, ex.getErrorKey().getKey());
			if (cause != null) {
				assertEquals(cause, ((TopLogicException) ex.getCause()).getErrorKey().getKey());
			}
		}
	}

	// Fixture

	private EventStreams streams(Intervals intervals) {
		return streams(intervals, Clock.systemUTC());
	}

	private EventStreams streams(Intervals intervals, Clock clock) {
		return track(new EventStreams(100, 100, clock, intervals));
	}

	private EventStreams track(EventStreams streams) {
		_allStreams.add(streams);
		return streams;
	}

	private StreamClient open(EventStreamMethodBuilder.Config config) throws Exception {
		return open(_streams, config, null, Map.of(), new StreamClient());
	}

	private StreamClient open(EventStreams streams, EventStreamMethodBuilder.Config config, Person account,
			Map<String, Object> parameters, StreamClient client) throws Exception {
		_clients.add(client);
		method(config, streams).handle(new ServiceRequest(client.request(), () -> account), parameters,
			client.response());
		return client.awaitOpen();
	}

	private static EventStreamMethod method(EventStreamMethodBuilder.Config config, EventStreams streams) {
		EventStreamMethodBuilder builder = TypedConfigUtil.createInstance(config);
		return builder.build("/events", List.of(PREFIX), () -> streams);
	}

	private static EventStreamMethodBuilder.Config changes() {
		return config(changeSource(CHANGE_CONTENT));
	}

	private static EventStreamMethodBuilder.Config dates() {
		return config(dateSource());
	}

	private static EventStreamMethodBuilder.Config changesAndDates() {
		return config(changeSource(CHANGE_CONTENT), dateSource());
	}

	private static EventStreamMethodBuilder.Config config(EventSource.Config<?>... sources) {
		EventStreamMethodBuilder.Config result =
			TypedConfiguration.newConfigItem(EventStreamMethodBuilder.Config.class);
		result.getSources().addAll(List.of(sources));
		return result;
	}

	private static ChangeEventSource.Config changeSource(String content) {
		return source(TypedConfiguration.newConfigItem(ChangeEventSource.Config.class), CHANGES, content);
	}

	private static DueDateEventSource.Config dateSource() {
		DueDateEventSource.Config result = TypedConfiguration.newConfigItem(DueDateEventSource.Config.class);
		result.setObjects(expr(TASKS));
		result.setDate(expr(DUE));
		return source(result, DATES, DUE_CONTENT);
	}

	private static <C extends EventSource.Config<?>> C source(C config, String name, String content) {
		config.setName(name);
		config.setContent(expr(content));
		if (config instanceof ChangeEventSource.Config changes) {
			changes.setTypes(List.of(TLModelPartRef.ref(TASK)));
		}
		return config;
	}

	private static com.top_logic.model.search.expr.config.dom.Expr expr(String source) {
		try {
			return ExprFormat.INSTANCE.getValue(null, source);
		} catch (com.top_logic.basic.config.ConfigurationException ex) {
			throw new AssertionError(ex);
		}
	}

	private static Date in(long millis) {
		return new Date(System.currentTimeMillis() + millis);
	}

	private static List<String> data(List<Received> events) {
		return events.stream().map(Received::data).toList();
	}

	private static Set<String> names(List<Received> events) {
		Set<String> result = new HashSet<>();
		events.forEach(event -> result.add(event.name()));
		return result;
	}

	private static void awaitSize(EventStreams streams, int size) throws InterruptedException {
		long stop = System.currentTimeMillis() + StreamClient.TIMEOUT;
		while (streams.size() != size) {
			assertTrue("Timeout, streams: " + streams.size(), System.currentTimeMillis() < stop);
			Thread.sleep(5);
		}
	}

	private TLObject newTask(String name) {
		return newTask(name, null);
	}

	private TLObject newTask(String name, Date due, Person... readers) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(ResKey.text("Test"))) {
			TLObject result = createTask("Task", name);
			result.tUpdateByName("due", due);
			result.tUpdateByName("readers", Set.of(readers));
			tx.commit();
			return result;
		}
	}

	private TLObject newObject(String type, String name) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(ResKey.text("Test"))) {
			TLObject result = createTask(type, name);
			tx.commit();
			return result;
		}
	}

	private TLObject createTask(String type, String name) {
		TLObject result = DynamicModelService.getFactoryFor("TestEventStream")
			.createObject((TLClass) TLModelUtil.findType("TestEventStream:" + type));
		result.tUpdateByName("name", name);
		synchronized (_created) {
			_created.add(result);
		}
		return result;
	}

	private static void commit(Runnable change) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(ResKey.text("Test"))) {
			change.run();
			tx.commit();
		}
	}

	/** Suite of the tests. */
	public static Test suite() {
		Test suite = ServiceTestSetup.createSetup(new TestSuite(TestEventStream.class),
			SearchBuilder.Module.INSTANCE,
			ModelService.Module.INSTANCE,
			ElementModelCacheService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			PersonManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			AccessManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			SchedulerService.Module.INSTANCE);
		return ElementWebTestSetup.createElementWebTestSetup(suite);
	}

}
