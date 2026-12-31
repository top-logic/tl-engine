/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.thread.ThreadContext;

/**
 * Tests {@link MetricHistory}.
 */
@SuppressWarnings("javadoc")
public class TestMetricHistory extends BasicTestCase {

	private static final long MINUTE = TimeUnit.MINUTES.toMillis(1);

	private static final long HOUR = TimeUnit.HOURS.toMillis(1);

	private static final long DAY = TimeUnit.DAYS.toMillis(1);

	private static final long MINUTE_RETENTION = 7 * DAY;

	private static final long HOUR_RETENTION = 365 * DAY;

	private static final String METRIC = "test.metric";

	private static final MetricKey KEY = MetricKey.create(METRIC, Map.of());

	private static final String NODE_1 = "node1";

	private static final String NODE_2 = "node2";

	/** A full hour. */
	private static final long START =
		ZonedDateTime.of(2026, 3, 10, 10, 0, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli();

	private MetricHistory _node1;

	private MetricHistory _node2;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		clearTable();
		_node1 = history(NODE_1);
		_node2 = history(NODE_2);
	}

	@Override
	protected void tearDown() throws Exception {
		clearTable();
		super.tearDown();
	}

	private static MetricHistory history(String node) throws SQLException {
		return new MetricHistory(pool(), node, MINUTE_RETENTION, HOUR_RETENTION);
	}

	public void testWriteAndRead() throws SQLException {
		MetricKey tagged = MetricKey.create(METRIC, Map.of("a", "x,y", "b", "Tür"));
		_node1.record(START + 12345, List.of(sample(KEY, 2, 5, 1, 4), sample(tagged, 1, 7, 7, 7),
			sample(MetricKey.create("test.other", Map.of()), 1, 1, 1, 1)));
		_node1.record(START + 3 * MINUTE, List.of(new MetricSample(KEY, 3, 6, null, null)));

		List<MetricTimeline> result = _node1.load(METRIC, null, START, START + HOUR, START + HOUR);

		assertEquals(2, result.size());
		MetricTimeline plain = timeline(result, NODE_1, Map.of());
		assertEquals(METRIC, plain.metric());
		assertEquals(MetricResolution.MINUTE, plain.resolution());
		assertEquals(List.of(new MetricPoint(START, 2, 5, 1.0, 4.0),
			new MetricPoint(START + 3 * MINUTE, 3, 6, null, null)), plain.points());
		assertEquals(2.5, plain.points().get(0).mean());
		assertEquals(List.of(new MetricPoint(START, 1, 7, 7.0, 7.0)),
			timeline(result, NODE_1, tagged.tags()).points());

		assertEquals("End is exclusive.", 1,
			timeline(_node1.load(METRIC, null, START, START + 3 * MINUTE, START + HOUR), NODE_1, Map.of()).points()
				.size());
	}

	/** Names are not restricted to certain characters. */
	public void testNames() throws SQLException {
		String node = "Knoten {ä}";
		String metric = "Aufträge – offen";
		MetricHistory history = history(node);
		MetricKey key = MetricKey.create(metric, Map.of());
		history.record(START, List.of(sample(key, 1, 1, 1, 1)));
		history.record(START, List.of(sample(key, 1, 1, 1, 1)));

		List<MetricTimeline> result = history.load(metric, node, START, START + HOUR, START + HOUR);
		assertEquals(1, result.size());
		assertEquals(node, result.get(0).node());
		assertEquals(metric, result.get(0).metric());
		assertEquals(2, result.get(0).points().get(0).count());
	}

	/** A minute that is recorded in two parts, e.g. before and after a restart, contains both. */
	public void testRecordSameMinuteTwice() throws SQLException {
		_node1.record(START, List.of(sample(KEY, 2, 5, 1, 4)));
		history(NODE_1).record(START + MINUTE - 1, List.of(sample(KEY, 1, 9, 9, 9)));
		assertEquals(List.of(new MetricPoint(START, 3, 14, 1.0, 9.0)), minutes(START, START + HOUR));
	}

	/** Sum, minimum and maximum of an hour are those of its minutes. */
	public void testCondense() throws SQLException {
		_node1.record(START, List.of(sample(KEY, 2, 5, 1, 4)));
		_node1.record(START + 30 * MINUTE, List.of(sample(KEY, 1, 9, 9, 9)));
		_node1.record(START + 59 * MINUTE, List.of(sample(KEY, 1, 0.5, 0.5, 0.5)));
		_node1.record(START + HOUR, List.of(sample(KEY, 1, 100, 100, 100)));

		_node1.condense(START + HOUR + 5 * MINUTE);

		assertEquals(List.of(new MetricPoint(START, 4, 14.5, 0.5, 9.0)), storedHours());

		// Condensing again changes nothing.
		_node1.condense(START + HOUR + 6 * MINUTE);
		assertEquals(List.of(new MetricPoint(START, 4, 14.5, 0.5, 9.0)), storedHours());
	}

	/** Values added to the last hour after it was condensed are not lost. */
	public void testCondenseLastHourAgain() throws SQLException {
		_node1.record(START, List.of(sample(KEY, 1, 1, 1, 1)));
		_node1.condense(START + HOUR);
		_node1.record(START + 59 * MINUTE, List.of(sample(KEY, 1, 2, 2, 2)));
		_node1.condense(START + 2 * HOUR);
		assertEquals(List.of(new MetricPoint(START, 2, 3, 1.0, 2.0)), storedHours());
	}

	/** The details of an hour neither appear in the plain history nor prevent creating the values of hours. */
	public void testDetails() throws SQLException {
		MetricKey detail = MetricKey.create(METRIC, Map.of("command", "save"));
		_node1.record(START, List.of(sample(KEY, 1, 1, 1, 1)));
		_node1.recordDetails(START + MINUTE, List.of(sample(detail, 1, 2, 2, 2)));
		_node1.recordDetails(START + 2 * MINUTE, List.of(sample(detail, 2, 5, 1, 4)));
		_node1.recordDetails(START + HOUR, List.of(sample(detail, 1, 9, 9, 9)));
		_node1.condense(START + HOUR + MINUTE);

		assertEquals(List.of(new MetricPoint(START, 1, 1, 1.0, 1.0)), storedHours());
		assertEquals(1, _node1.load(METRIC, null, START, START + HOUR, START + HOUR).size());

		List<MetricTimeline> details = _node1.loadDetails(METRIC, NODE_1, START + 30 * MINUTE, START + 2 * HOUR);
		assertEquals(List.of(new MetricPoint(START, 3, 7, 1.0, 4.0), new MetricPoint(START + HOUR, 1, 9, 9.0, 9.0)),
			timeline(details, NODE_1, detail.tags()).points());
		assertEquals(List.of(), _node1.loadDetails(METRIC, NODE_2, START, START + 2 * HOUR));

		_node1.deleteExpired(START + 367 * DAY);
		assertEquals(List.of(), _node1.loadDetails(METRIC, null, START, START + 2 * HOUR));
	}

	/** The histories of a metric with the same values on all nodes complement each other. */
	public void testJoin() throws SQLException {
		_node1.record(START, List.of(sample(KEY, 1, 1, 1, 1)));
		_node2.record(START, List.of(sample(KEY, 1, 2, 2, 2)));
		_node2.record(START + MINUTE, List.of(sample(KEY, 1, 3, 3, 3)));

		assertEquals(List.of(NODE_1, NODE_2), _node1.loadNodes(START, START + HOUR));
		assertEquals(List.of(), _node1.loadNodes(START + HOUR, START + 2 * HOUR));

		List<MetricTimeline> joined =
			MetricHistory.join(_node1.load(METRIC, null, START, START + HOUR, START + HOUR));
		assertEquals(1, joined.size());
		assertNull(joined.get(0).node());
		assertEquals(List.of(new MetricPoint(START, 1, 1, 1.0, 1.0), new MetricPoint(START + MINUTE, 1, 3, 3.0, 3.0)),
			joined.get(0).points());
	}

	/** After a pause of the application, all hours before are completed. */
	public void testCondenseAfterGap() throws SQLException {
		_node1.record(START, List.of(sample(KEY, 1, 1, 1, 1)));
		_node1.record(START + HOUR + MINUTE, List.of(sample(KEY, 1, 2, 2, 2)));
		_node1.record(START + 40 * HOUR, List.of(sample(KEY, 1, 3, 3, 3)));

		_node1.condense(START + 100 * HOUR);

		assertEquals(List.of(
			new MetricPoint(START, 1, 1, 1.0, 1.0),
			new MetricPoint(START + HOUR, 1, 2, 2.0, 2.0),
			new MetricPoint(START + 40 * HOUR, 1, 3, 3.0, 3.0)), storedHours());
	}

	public void testDeleteExpired() throws SQLException {
		_node1.record(START, List.of(sample(KEY, 1, 1, 1, 1)));
		_node1.record(START + 59 * MINUTE, List.of(sample(KEY, 1, 1, 1, 1)));
		_node1.record(START + HOUR, List.of(sample(KEY, 1, 2, 2, 2)));
		_node1.condense(START + 2 * HOUR);

		_node1.deleteExpired(START + MINUTE_RETENTION + 30 * MINUTE);
		assertEquals("The minutes of an hour expire together.", 3, count(MetricResolution.MINUTE));

		_node1.deleteExpired(START + MINUTE_RETENTION + HOUR);
		assertEquals(1, count(MetricResolution.MINUTE));
		assertEquals(2, count(MetricResolution.HOUR));

		// The hours survive another run without their minutes.
		_node1.condense(START + MINUTE_RETENTION + HOUR);
		assertEquals(2, storedHours().size());

		// Expired rows of a node that no longer exists are deleted by the others.
		_node2.deleteExpired(START + HOUR_RETENTION + HOUR);
		assertEquals(0, count(MetricResolution.MINUTE));
		assertEquals(1, count(MetricResolution.HOUR));
	}

	/** Each node only condenses its own values. */
	public void testNodes() throws SQLException {
		_node1.record(START, List.of(sample(KEY, 1, 1, 1, 1)));
		_node2.record(START, List.of(sample(KEY, 1, 2, 2, 2)));

		_node1.condense(START + HOUR);
		assertEquals(1, count(MetricResolution.HOUR));
		_node2.condense(START + HOUR);
		assertEquals(2, count(MetricResolution.HOUR));

		List<MetricTimeline> all = _node1.load(METRIC, null, START, START + HOUR, START + HOUR);
		assertEquals(2, all.size());
		assertEquals(1.0, timeline(all, NODE_1, Map.of()).points().get(0).sum());
		assertEquals(2.0, timeline(all, NODE_2, Map.of()).points().get(0).sum());

		List<MetricTimeline> single = _node1.load(METRIC, NODE_2, START, START + HOUR, START + HOUR);
		assertEquals(1, single.size());
		assertEquals(NODE_2, single.get(0).node());
	}

	/** Nodes writing, condensing and deleting at the same time do not disturb each other. */
	public void testConcurrentNodes() throws Exception {
		int nodes = 4;
		int minutes = 90;
		List<Throwable> failures = new ArrayList<>();
		List<Thread> threads = new ArrayList<>();
		for (int n = 0; n < nodes; n++) {
			MetricHistory history = history("concurrent" + n);
			threads.add(new Thread(() -> {
				try {
					ThreadContext.inSystemContext(TestMetricHistory.class, () -> {
						runNode(history, minutes);
						return null;
					});
				} catch (Throwable ex) {
					synchronized (failures) {
						failures.add(ex);
					}
				}
			}));
		}
		threads.forEach(Thread::start);
		for (Thread thread : threads) {
			thread.join();
		}
		if (!failures.isEmpty()) {
			throw new AssertionError("Concurrent access failed.", failures.get(0));
		}

		for (MetricTimeline timeline : _node1.load(METRIC, null, START, START + 2 * HOUR, START + 2 * HOUR)) {
			assertEquals(minutes, timeline.points().size());
		}
		List<MetricTimeline> hours = _node1.load(METRIC, null, START, START + 2 * DAY, START + 2 * DAY);
		assertEquals(nodes, hours.size());
		for (MetricTimeline timeline : hours) {
			assertEquals(List.of(new MetricPoint(START, 60, 60, 1.0, 1.0),
				new MetricPoint(START + HOUR, 30, 30, 1.0, 1.0)), timeline.points());
		}
	}

	private static void runNode(MetricHistory history, int minutes) throws SQLException {
		for (int minute = 0; minute < minutes; minute++) {
			long time = START + minute * MINUTE;
			history.record(time - MINUTE_RETENTION - 3 * HOUR, List.of(sample(KEY, 1, 1, 1, 1)));
			history.record(time, List.of(sample(KEY, 1, 1, 1, 1)));
			if (minute % 10 == 0) {
				history.condense(time);
				history.deleteExpired(time);
			}
		}
		history.condense(START + 2 * HOUR);
	}

	/** A long time range includes the values of the current hour, although they are not condensed yet. */
	public void testQueryHours() throws SQLException {
		_node1.record(START, List.of(sample(KEY, 1, 1, 1, 1)));
		_node1.condense(START + HOUR);
		_node1.record(START + HOUR, List.of(sample(KEY, 1, 2, 2, 2)));
		_node1.record(START + 2 * HOUR, List.of(sample(KEY, 1, 3, 3, 3)));
		_node1.record(START + 2 * HOUR + MINUTE, List.of(sample(KEY, 1, 4, 4, 4)));

		long now = START + 2 * HOUR + 2 * MINUTE;
		List<MetricTimeline> result = _node1.load(METRIC, null, now - 7 * DAY, now, now);

		assertEquals(1, result.size());
		assertEquals(MetricResolution.HOUR, result.get(0).resolution());
		assertEquals(List.of(
			new MetricPoint(START, 1, 1, 1.0, 1.0),
			new MetricPoint(START + HOUR, 1, 2, 2.0, 2.0),
			new MetricPoint(START + 2 * HOUR, 2, 7, 3.0, 4.0)), result.get(0).points());
	}

	/** A short time range whose minutes have expired is answered with hours. */
	public void testQueryExpiredMinutes() throws SQLException {
		_node1.record(START, List.of(sample(KEY, 1, 1, 1, 1)));
		_node1.condense(START + HOUR);

		long now = START + 30 * DAY;
		List<MetricTimeline> result = _node1.load(METRIC, null, START, START + DAY, now);
		assertEquals(MetricResolution.HOUR, result.get(0).resolution());
		assertEquals(1, result.get(0).points().size());
	}

	/** The hour that occurs twice at the end of daylight saving time has two values. */
	public void testDaylightSavingTime() throws SQLException {
		ZonedDateTime first = ZonedDateTime.of(2026, 10, 25, 2, 0, 0, 0, ZoneId.of("Europe/Berlin"))
			.withEarlierOffsetAtOverlap();
		ZonedDateTime second = first.withLaterOffsetAtOverlap();
		long firstTime = first.toInstant().toEpochMilli();
		long secondTime = second.toInstant().toEpochMilli();
		assertEquals(HOUR, secondTime - firstTime);

		_node1.record(firstTime, List.of(sample(KEY, 1, 1, 1, 1)));
		_node1.record(secondTime, List.of(sample(KEY, 1, 2, 2, 2)));
		_node1.condense(secondTime + HOUR);

		assertEquals(List.of(new MetricPoint(firstTime, 1, 1, 1.0, 1.0),
			new MetricPoint(secondTime, 1, 2, 2.0, 2.0)),
			_node1.load(METRIC, null, firstTime, firstTime + 2 * DAY, firstTime + 60 * DAY).get(0).points());
	}

	private List<MetricPoint> minutes(long from, long to) throws SQLException {
		return timeline(_node1.load(METRIC, null, from, to, to), NODE_1, Map.of()).points();
	}

	/** The values stored for hours, without values created from minutes for the query. */
	private List<MetricPoint> storedHours() throws SQLException {
		long now = START + 60 * DAY;
		return timeline(_node1.load(METRIC, null, START - DAY, now, now), NODE_1, Map.of()).points();
	}

	private static MetricTimeline timeline(List<MetricTimeline> timelines, String node, Map<String, String> tags) {
		List<MetricTimeline> matching = timelines.stream()
			.filter(timeline -> timeline.node().equals(node) && timeline.tags().equals(tags))
			.toList();
		assertEquals(1, matching.size());
		return matching.get(0);
	}

	private static MetricSample sample(MetricKey key, long count, double sum, double min, double max) {
		return new MetricSample(key, count, sum, min, max);
	}

	private static int count(MetricResolution resolution) throws SQLException {
		PooledConnection connection = pool().borrowReadConnection();
		try (PreparedStatement statement = connection.prepareStatement(
			"SELECT COUNT(*) FROM " + MetricHistory.TABLE + " WHERE RESOLUTION = " + resolution.getMillis());
				var result = statement.executeQuery()) {
			assertTrue(result.next());
			return result.getInt(1);
		} finally {
			pool().releaseReadConnection(connection);
		}
	}

	/** Removes all values. */
	static void clearTable() throws SQLException {
		PooledConnection connection = pool().borrowWriteConnection();
		try (PreparedStatement statement = connection.prepareStatement("DELETE FROM " + MetricHistory.TABLE)) {
			statement.executeUpdate();
			connection.commit();
		} finally {
			pool().releaseWriteConnection(connection);
		}
	}

	private static ConnectionPool pool() {
		return ConnectionPoolRegistry.getDefaultConnectionPool();
	}

	public static Test suite() {
		return KBSetup.getKBTest(TestMetricHistory.class);
	}

}
