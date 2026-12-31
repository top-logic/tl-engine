/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

import jakarta.servlet.AsyncContext;

import com.top_logic.basic.Logger;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.sched.Timetable;
import com.top_logic.basic.sched.TimetableAlarm;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.changelog.ChangeLogBuilder;
import com.top_logic.element.changelog.ChangeSetRestriction;
import com.top_logic.element.changelog.model.Change;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.RefetchTimeout;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.servlet.AsyncRequestListener;
import com.top_logic.layout.servlet.EventStreamWriter;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.duedate.DueDatePosition;
import com.top_logic.model.duedate.DueDates;
import com.top_logic.model.duedate.DueObject;
import com.top_logic.model.duedate.NextDueDate;
import com.top_logic.model.listen.ObjectObserver;
import com.top_logic.model.listen.ObjectObserver.Changes;
import com.top_logic.model.listen.impl.ModelEventSettings;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.providers.ScriptDueDates;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.service.openapi.server.impl.FailureMessages;
import com.top_logic.service.openapi.server.impl.ServiceRequest;
import com.top_logic.service.openapi.server.stream.EventStreams.Intervals;
import com.top_logic.service.openapi.server.stream.EventStreams.Slot;
import com.top_logic.service.openapi.server.stream.StreamPosition.ChangePosition;
import com.top_logic.service.openapi.server.stream.StreamPosition.DateRun;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * An open connection of a client that receives events.
 *
 * <p>
 * A stream has no thread, while there is nothing to do. It is {@link #wake() woken up} by a commit that
 * changes an observed object, and by its timetable. It then works in a thread of the
 * {@link EventStreams}, until everything since its {@link StreamPosition position} is done: first the
 * changes, which are read from the history, then the dates that are reached. There is never more than one
 * thread working for a stream.
 * </p>
 *
 * <p>
 * The work is divided into steps. Each step calculates a limited number of events in the context of the
 * account with its current rights. The events are written after this context has ended, so that a client
 * that does not read occupies nothing but the thread.
 * </p>
 *
 * <h2>Disclosed position</h2>
 *
 * <p>
 * The identifiers sent to the client contain a position, which any client can decode. The position of
 * the work names the last examined object, also if the account must not see it, and moves whenever such
 * an object is changed. Therefore, the client gets another, {@link #_disclosed disclosed} position. It is
 * never after the position of the work, and there is no event between the two, so that a client that
 * continues there neither misses an event nor gets one twice. It only moves
 * </p>
 *
 * <ul>
 * <li>to the object of an event that is sent,</li>
 * <li>to the end of a section of the history, which is always at a multiple of the same number of revisions, and</li>
 * <li>to the end of the work started at the beginning or by {@link Appointment#REFRESH}, i.e. at a time
 * that does not depend on the data.</li>
 * </ul>
 */
final class EventStream {

	/** What a stream does at certain times. */
	private enum Appointment {

		/** Send a sign of life. */
		HEARTBEAT,

		/** Check the login of the account again. */
		LOGIN,

		/** Look for changes and dates without being notified. */
		REFRESH,

		/** The next date in the data is reached. */
		DATE;

	}

	/** Whether a thread is working for this stream. */
	private enum Activity {

		/** No thread is working. */
		IDLE,

		/** A thread is working, or is requested. */
		ACTIVE,

		/** There is more to do, when the thread has finished its work. */
		WOKEN,

		/** The stream has ended and everything is released. */
		ENDED;

	}

	/**
	 * An event to send.
	 *
	 * @param position
	 *        The position of the work after the event.
	 * @param disclosed
	 *        The position the client gets with the event.
	 */
	private record Event(String name, String data, StreamPosition position, StreamPosition disclosed) {
		// Pure data.
	}

	/** A change that may be an event of the given source. */
	private record SourceChange(long revision, ObjectKey object, int sourceIndex, ChangeEventSource source,
			Change change) {

		static final Comparator<SourceChange> ORDER = Comparator.comparingLong(SourceChange::revision)
			.thenComparing(SourceChange::object, KBUtils.KEY_ORDER).thenComparingInt(SourceChange::sourceIndex);

	}

	/** The source of dates for the parameters of the request. */
	private record DateSource(DueDateEventSource source, ScriptDueDates script, DueDates<TLObject> dates,
			ObjectObserver observer) {
		// Pure data.
	}

	private interface Output {
		void writeTo(EventStreamWriter writer) throws IOException;
	}

	/** Reports the end of the request to the stream, but does not keep the stream afterwards. */
	private static final class RequestListener extends AsyncRequestListener {

		private volatile EventStream _stream;

		RequestListener(AsyncContext context, EventStream stream) {
			super(context, "Event stream '" + stream._method.getPath() + "'");
			_stream = stream;
		}

		@Override
		protected void requestEnded() {
			EventStream stream = _stream;
			if (stream != null) {
				_stream = null;
				stream.requestEnded();
			}
		}
	}

	/** Longest time after which the alarm looks at the clock. */
	private static final long CLOCK_CHECK_INTERVAL = 60_000;

	/** Largest number of revisions whose changes are read at once. */
	private static final int MAX_REVISIONS = 100;

	/** Number of events calculated in a step. */
	private static final int MAX_EVENTS = 50;

	/** Number of characters of the events of a step, after which it ends. */
	private static final int MAX_EVENT_LENGTH = 256 * 1024;

	/** Milliseconds, after which a step ends, also if it has found no event. */
	private static final long MAX_STEP_DURATION = 1_000;

	/**
	 * How much older than its {@link StreamPosition#time() time} the content of a position may be. Is
	 * longer than the {@link Intervals#refresh() time} between two runs.
	 */
	private static final long POSITION_TOLERANCE = 15 * 60_000;

	/** Allowed difference of the clocks of two cluster nodes. */
	private static final long CLOCK_TOLERANCE = 60_000;

	/** Seconds to wait for the end of a write access, before the container ends the request. */
	private static final int END_TIMEOUT_SECONDS = 10;

	private final EventStreamMethod _method;

	private final EventStreams _streams;

	private final Slot _slot;

	private final ServiceRequest _request;

	private final Person _account;

	private final Map<String, Object> _parameters;

	private final AsyncContext _context;

	private final String _lastEventId;

	private final AtomicReference<Activity> _activity = new AtomicReference<>(Activity.IDLE);

	/** Whether the stream should end. */
	private volatile boolean _ending;

	/** Must be held while the request or its response is used. */
	private final ReentrantLock _requestLock = new ReentrantLock();

	/** Whether the request and its response must not be used any more. */
	private volatile boolean _requestEnded;

	private final Timetable<Appointment> _timetable;

	// The following is only used by the thread working for this stream.

	private boolean _opened;

	private TimetableAlarm _alarm;

	private ObjectObserver _changeObserver;

	private List<DateSource> _dateSources = List.of();

	/** What has been examined. */
	private StreamPosition _position;

	/** The position the client gets, see the class comment. */
	private StreamPosition _disclosed;

	/** Whether there may be changes that are not done. */
	private boolean _changesOpen = true;

	/** Whether the position is disclosed, when all changes are done. */
	private boolean _discloseChanges = true;

	/** Changes that have been read, but are not done. */
	private final Deque<SourceChange> _changes = new ArrayDeque<>();

	/** The last revision whose changes are in {@link #_changes}, <code>0</code>, if none were read. */
	private long _lastReadRevision;

	/** Whether there were further revisions after the {@link #_lastReadRevision last one read}. */
	private boolean _sectionEnd;

	/** Whether there may be reached dates that are not done. */
	private boolean _datesOpen = true;

	/** Whether the position is disclosed, when all reached dates are done. */
	private boolean _discloseDates = true;

	/** Whether to do nothing until the next {@link Appointment#REFRESH}, because of a failure. */
	private boolean _suspended;

	/** The reached dates of the current source that are not done, <code>null</code>, if not read. */
	private Deque<DueObject<TLObject>> _dueObjects;

	/**
	 * Creates an {@link EventStream}.
	 *
	 * @param method
	 *        The operation.
	 * @param streams
	 *        Provides the threads.
	 * @param slot
	 *        The permission for this stream, is released at its end.
	 * @param request
	 *        The request of the client.
	 * @param parameters
	 *        The values of the parameters of the operation.
	 * @param context
	 *        The asynchronous context of the request.
	 * @param lastEventId
	 *        The position the client has sent, <code>null</code>, if it connects for the first time.
	 */
	EventStream(EventStreamMethod method, EventStreams streams, Slot slot, ServiceRequest request,
			Map<String, Object> parameters, AsyncContext context, String lastEventId) {
		_method = method;
		_streams = streams;
		_slot = slot;
		_request = request;
		_account = request.getAccount();
		_parameters = new HashMap<>(parameters);
		_context = context;
		_lastEventId = lastEventId;
		_timetable = new Timetable<>(streams.clock(), CLOCK_CHECK_INTERVAL);
	}

	/**
	 * Starts sending events. Must be called once.
	 */
	void start() {
		_context.addListener(new RequestListener(_context, this));
		if (!_streams.add(this)) {
			_ending = true;
		}
		wake();
	}

	/**
	 * Lets this stream look for something to do. Returns at once, can be called in any thread.
	 */
	void wake() {
		Activity before = _activity.getAndUpdate(activity -> switch (activity) {
			case IDLE -> Activity.ACTIVE;
			case ACTIVE -> Activity.WOKEN;
			default -> activity;
		});
		if (before == Activity.IDLE) {
			requestThread();
		}
	}

	/**
	 * Lets this stream end. Returns at once, can be called in any thread.
	 */
	void end() {
		_ending = true;
		wake();
	}

	/** Called by the container before the request ends. */
	private void requestEnded() {
		boolean locked = false;
		try {
			locked = _requestLock.tryLock(END_TIMEOUT_SECONDS, TimeUnit.SECONDS);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
		_requestEnded = true;
		if (locked) {
			_requestLock.unlock();
		}
		end();
	}

	private void requestThread() {
		try {
			_streams.execute(this::work);
		} catch (RejectedExecutionException ex) {
			// The server has been shut down.
			release();
		}
	}

	/** Entry of the thread working for this stream. */
	private void work() {
		try {
			run();
		} catch (IOException ex) {
			Logger.debug(() -> "The client of " + this + " is gone: " + ex.getMessage(), EventStream.class);
			_ending = true;
		} catch (Throwable ex) {
			Logger.error("Unexpected failure in " + this + ", the connection is closed.", ex, EventStream.class);
			_ending = true;
		}

		if (_ending) {
			release();
		} else if (!_activity.compareAndSet(Activity.ACTIVE, Activity.IDLE)) {
			_activity.set(Activity.ACTIVE);
			requestThread();
		}
	}

	/**
	 * Ends the request and releases everything. Must only be called, when no thread is working for this
	 * stream.
	 */
	private void release() {
		_activity.set(Activity.ENDED);
		try {
			if (_alarm != null) {
				_alarm.close();
			}
			if (_changeObserver != null) {
				_changeObserver.close();
			}
			_dateSources.forEach(source -> source.observer().close());
			endRequest();
		} catch (RuntimeException ex) {
			Logger.error("Failed to release " + this + ".", ex, EventStream.class);
		} finally {
			_streams.remove(this);
			_slot.release();
		}
	}

	private void endRequest() {
		_requestLock.lock();
		try {
			if (!_requestEnded) {
				_requestEnded = true;
				AsyncRequestListener.complete(_context);
			}
		} finally {
			_requestLock.unlock();
		}
	}

	private void run() throws IOException {
		if (_ending) {
			return;
		}
		if (!_opened) {
			open();
			_opened = true;
		}
		try {
			do {
				keepAppointments();
			} while (!_ending && !_suspended && step());
		} catch (RuntimeException ex) {
			Logger.error("Failed to determine the events of " + this + ", trying again later.", ex, EventStream.class);
			// Continue after the last event sent.
			_changes.clear();
			_lastReadRevision = 0;
			_dueObjects = null;
			_suspended = true;
			_timetable.schedule(Appointment.REFRESH, now() + intervals().retry());
		}
	}

	private void open() throws IOException {
		write(EventStreamWriter::open);

		long now = now();
		_timetable.schedule(Appointment.HEARTBEAT, now + intervals().heartbeat());
		_timetable.schedule(Appointment.LOGIN, now + intervals().login());
		_timetable.schedule(Appointment.REFRESH, now + intervals().refresh());
		_alarm = TimetableAlarm.open(_timetable, _streams.timers(), this::wake);

		StreamPosition resumed = inContext(() -> {
			// Observe before the position is determined, so that no change is missed.
			ModelEventSettings settings = GlobalModelEventForwarder.configuredSettings();
			if (!_method.getChanges().isEmpty()) {
				_changeObserver = ObjectObserver.observe(settings,
					_method.getChanges().stream().map(ChangeEventSource::getTypes).flatMap(Collection::stream).toList(),
					this::wake);
			}
			_dateSources = new ArrayList<>();
			for (DueDateEventSource source : _method.getDates()) {
				ScriptDueDates script = source.getDates(_parameters);
				_dateSources.add(new DateSource(source, script, new DueDates<>(script),
					ObjectObserver.observe(settings, script.getTypes(), this::wake)));
			}

			StreamPosition position = resume();
			_position = position != null ? position : StreamPosition.upTo(new DueDatePosition(now(), sessionRevision()));
			_disclosed = _position;
			return position;
		});
		boolean first = _lastEventId == null || _lastEventId.isBlank();
		if (resumed == null && !first) {
			write(writer -> writer.event(EventStreamMethod.RESET_EVENT, _disclosed.encode(),
				EventStreamMethod.RESET_DATA));
		} else {
			sendPosition();
		}
	}

	/**
	 * The position the client has sent.
	 *
	 * @return <code>null</code>, if there is none, or if it is invalid or too old.
	 */
	private StreamPosition resume() {
		KnowledgeBase kb = kb();
		HistoryManager history = kb.getHistoryManager();
		history.updateSessionRevision();
		if (_lastEventId == null || _lastEventId.isBlank()) {
			return null;
		}
		StreamPosition position = StreamPosition.decode(_lastEventId.strip(), kb.getMORepository());
		if (position == null || !isKnown(position)) {
			return null;
		}

		if (position.newestRevision() > history.getSessionRevision()) {
			// From another cluster node, whose commits have not arrived here.
			try {
				kb.refetch();
			} catch (RefetchTimeout ex) {
				throw new KnowledgeBaseRuntimeException(ex);
			}
			history.updateSessionRevision();
			if (position.newestRevision() > history.getSessionRevision()) {
				return null;
			}
		}

		long now = now();
		long latest = now + CLOCK_TOLERANCE;
		DateRun run = position.run();
		if (position.time() > latest || position.dates().time() > latest
			|| (run != null && (run.target().time() > latest || run.target().time() < position.dates().time()
				|| run.target().revision() < position.dates().revision()))) {
			return null;
		}

		long oldest = now - _method.getReplayDuration();
		long oldestContent = oldest - POSITION_TOLERANCE;
		if (position.time() < oldest || position.dates().time() < oldestContent
			|| position.oldestRevision() < history.getFirstRevision()
			|| position.oldestRevision() < history.getRevisionAt(oldestContent).getCommitNumber()) {
			return null;
		}
		return position;
	}

	/** Whether the sources of the position still exist. */
	private boolean isKnown(StreamPosition position) {
		String changeSource = position.changes().source();
		if (changeSource != null && changeSourceIndex(changeSource) < 0) {
			return false;
		}
		DateRun run = position.run();
		return run == null || run.source() == null || dateSourceIndex(run.source()) >= 0;
	}

	private int changeSourceIndex(String name) {
		List<ChangeEventSource> sources = _method.getChanges();
		for (int n = 0; n < sources.size(); n++) {
			if (sources.get(n).getName().equals(name)) {
				return n;
			}
		}
		return -1;
	}

	private int dateSourceIndex(String name) {
		for (int n = 0; n < _dateSources.size(); n++) {
			if (_dateSources.get(n).source().getName().equals(name)) {
				return n;
			}
		}
		return -1;
	}

	private void keepAppointments() throws IOException {
		for (Appointment appointment : _timetable.takeDue()) {
			switch (appointment) {
				case HEARTBEAT -> {
					sendPosition();
					_timetable.schedule(appointment, now() + intervals().heartbeat());
				}
				case LOGIN -> {
					if (!isStillAuthenticated()) {
						Logger.info("The login of the client has become invalid, ending " + this + ".",
							EventStream.class);
						_ending = true;
						return;
					}
					_timetable.schedule(appointment, now() + intervals().login());
				}
				case REFRESH -> {
					_suspended = false;
					_changesOpen = true;
					_discloseChanges = true;
					_datesOpen = true;
					_discloseDates = true;
					_timetable.schedule(appointment, now() + intervals().refresh());
				}
				case DATE -> _datesOpen = true;
			}
		}
	}

	private boolean isStillAuthenticated() {
		_requestLock.lock();
		try {
			return !_requestEnded && _request.isStillAuthenticated();
		} finally {
			_requestLock.unlock();
		}
	}

	private void sendPosition() throws IOException {
		_disclosed = _disclosed.at(now());
		write(writer -> writer.id(_disclosed.encode()));
	}

	private void write(Output output) throws IOException {
		_requestLock.lock();
		try {
			if (_requestEnded) {
				throw new IOException("The request has ended.");
			}
			output.writeTo(new EventStreamWriter(_context.getResponse()));
		} catch (IllegalStateException ex) {
			// The container has ended the request.
			throw new IOException(ex);
		} finally {
			_requestLock.unlock();
		}
	}

	/**
	 * Sends some events.
	 *
	 * @return Whether there may be more.
	 */
	private boolean step() throws IOException {
		List<Event> events = new ArrayList<>();
		StreamPosition[] position = { _position.at(now()) };
		boolean more = inContext(() -> {
			kb().getHistoryManager().updateSessionRevision();
			takeNotifications();
			if (_position.run() == null && _changesOpen) {
				position[0] = processChanges(position[0], events);
			} else if (_datesOpen || _position.run() != null) {
				position[0] = processDates(position[0], events);
			} else {
				return false;
			}
			return true;
		});
		for (Event event : events) {
			if (_ending) {
				return false;
			}
			write(writer -> writer.event(event.name(), event.disclosed().encode(), event.data()));
			_position = event.position();
			_disclosed = event.disclosed();
		}
		_position = position[0];
		if (_discloseDates && !_datesOpen && _position.run() == null) {
			// Only now, because the events of the last step of the run are sent.
			_disclosed = _disclosed.withDates(_position.dates());
			_discloseDates = false;
		}
		return more;
	}

	/** Checks what has changed since the last step. */
	private void takeNotifications() {
		if (_changeObserver != null && _changeObserver.discardChanges()) {
			_changesOpen = true;
		}
		for (DateSource source : _dateSources) {
			Changes changes = source.observer().takeChanges();
			if (!changes.objects().isEmpty() && !_datesOpen) {
				scheduleDate(source.dates().getNext(changes.objects(), _position.dates()));
			}
		}
	}

	/**
	 * Processes some changes.
	 *
	 * @return The new position.
	 */
	private StreamPosition processChanges(StreamPosition position, List<Event> events) {
		if (_changes.isEmpty()) {
			long last = sessionRevision();
			ChangePosition done = position.changes();
			if (_lastReadRevision > done.revision() || (_lastReadRevision == done.revision() && done.object() != null)) {
				// Everything read is done.
				done = ChangePosition.upTo(_lastReadRevision);
				position = position.withChanges(done);
				if (_sectionEnd) {
					_disclosed = _disclosed.withChanges(done);
				}
			}
			if (_method.getChanges().isEmpty() || (done.object() == null && done.revision() >= last)) {
				_changesOpen = false;
				done = ChangePosition.upTo(Math.max(last, done.revision()));
				if (_discloseChanges) {
					_disclosed = _disclosed.withChanges(done);
					_discloseChanges = false;
				}
				return position.withChanges(done);
			}
			readChanges(done, last);
		}

		ChangeSetRestriction restriction = isRestricted() ? new ChangeSetRestriction(_account) : null;
		Budget budget = new Budget();
		while (!_changes.isEmpty() && !budget.isExhausted()) {
			SourceChange next = _changes.removeFirst();
			ChangePosition done = new ChangePosition(next.revision(), next.object(), next.source().getName());
			position = position.withChanges(done);
			Change visible = restriction == null ? next.change() : restriction.restrict(next.change());
			if (visible != null) {
				budget.add(events, event(next.source(), next.object(), position,
					_disclosed.at(position.time()).withChanges(done), visible.getObject(), visible));
			}
		}
		return position;
	}

	/** Reads the changes of the next revisions. */
	private void readChanges(ChangePosition done, long last) {
		HistoryManager history = kb().getHistoryManager();
		long first = done.object() == null ? done.revision() + 1 : done.revision();
		// Sections end at fixed revisions, see the class comment.
		long stop = Math.min((first / MAX_REVISIONS + 1) * MAX_REVISIONS - 1, last);
		List<ChangeEventSource> sources = _method.getChanges();
		Collection<ChangeSet> changeSets = new ChangeLogBuilder(kb(), ModelService.getApplicationModel())
			.setStartRev(history.getRevision(first))
			.setStopRev(history.getRevision(stop))
			.setFilter(change -> sources.stream().anyMatch(source -> source.accepts(change)))
			.build();

		List<SourceChange> result = new ArrayList<>();
		for (ChangeSet changeSet : changeSets) {
			long revision = changeSet.getRevision().getCommitNumber();
			for (Change change : changeSet.getChanges()) {
				ObjectKey object = KBUtils.ensureHistoryContext(change.getObject().tId(), Revision.CURRENT_REV);
				for (int n = 0; n < sources.size(); n++) {
					if (sources.get(n).accepts(change)) {
						result.add(new SourceChange(revision, object, n, sources.get(n), change));
					}
				}
			}
		}
		if (done.object() != null) {
			SourceChange lastDone = new SourceChange(done.revision(), done.object(), changeSourceIndex(done.source()),
				null, null);
			result.removeIf(change -> SourceChange.ORDER.compare(change, lastDone) <= 0);
		}
		result.sort(SourceChange.ORDER);
		_changes.addAll(result);
		_lastReadRevision = stop;
		_sectionEnd = stop < last;
	}

	/**
	 * Processes some reached dates.
	 *
	 * @return The new position.
	 */
	private StreamPosition processDates(StreamPosition position, List<Event> events) {
		DateRun run = position.run();
		if (run == null) {
			DueDatePosition target =
				new DueDatePosition(Math.max(now(), position.dates().time()), sessionRevision());
			run = new DateRun(target, null, null);
			position = position.withRun(run);
			_datesOpen = false;
		}

		int index = run.source() == null ? 0 : dateSourceIndex(run.source());
		if (index >= _dateSources.size()) {
			return finishDates(position.withDates(run.target()));
		}
		DateSource source = _dateSources.get(index);
		if (_dueObjects == null) {
			_dueObjects = new ArrayDeque<>(source.dates().getDue(run.target(), position.dates(), run.object()));
		}

		Budget budget = new Budget();
		String name = source.source().getName();
		while (!_dueObjects.isEmpty() && !budget.isExhausted()) {
			DueObject<TLObject> next = _dueObjects.removeFirst();
			ObjectKey key = next.object().tId();
			position = position.withRun(new DateRun(run.target(), name, key));
			if (isDue(source, next, run.target())) {
				DateRun done = position.run();
				budget.add(events, event(source.source(), key, position,
					_disclosed.at(position.time()).withDates(disclosedStart(done)).withRun(done), next.object()));
			}
		}
		if (!_dueObjects.isEmpty()) {
			return position;
		}

		_dueObjects = null;
		if (index + 1 < _dateSources.size()) {
			String nextName = _dateSources.get(index + 1).source().getName();
			return position.withRun(new DateRun(run.target(), nextName, null));
		}
		return finishDates(position.withDates(run.target()));
	}

	/**
	 * The start of the given run for the client: the last run with an event.
	 *
	 * <p>
	 * The runs since then have found nothing that the client may know. Their time would tell that
	 * something was due.
	 * </p>
	 */
	private DueDatePosition disclosedStart(DateRun run) {
		DateRun last = _disclosed.run();
		return last == null || last.target().equals(run.target()) ? _disclosed.dates() : last.target();
	}

	/** Determines the next date after a run. */
	private StreamPosition finishDates(StreamPosition position) {
		_timetable.schedule(Appointment.DATE, Timetable.NO_DATE);
		for (DateSource source : _dateSources) {
			NextDueDate<TLObject> next = source.dates().getNext(position.dates());
			source.observer().setTypes(source.script().getTypes());
			if (next.failures().isEmpty()) {
				scheduleDate(next);
			} else {
				// Do not try again at once.
				scheduleDate(now() + intervals().retry());
			}
		}
		return position;
	}

	private void scheduleDate(NextDueDate<TLObject> next) {
		if (!next.failures().isEmpty()) {
			// The failure is reported by the next run.
			scheduleDate(now());
		} else if (next.date() != null) {
			scheduleDate(next.date().getTime());
		}
	}

	private void scheduleDate(long date) {
		// The time 0 stands for no date.
		long time = Math.max(1, date);
		long current = _timetable.getDate(Appointment.DATE);
		if (current == Timetable.NO_DATE || time < current) {
			_timetable.schedule(Appointment.DATE, time);
		}
	}

	/** Whether the object is still due and visible for the account. */
	private boolean isDue(DateSource source, DueObject<TLObject> due, DueDatePosition target) {
		TLObject object = due.object();
		if (due.isFailed()) {
			logFailure(source.source(), object.tId(), due.failure());
			return false;
		}
		if (!object.tValid() || (isRestricted() && !ModelAccessRights.getInstance().isReadAllowed(_account, object))) {
			return false;
		}
		try {
			Date date = source.script().getDueDate(object);
			return date != null && date.getTime() <= target.time();
		} catch (RuntimeException | StackOverflowError ex) {
			logFailure(source.source(), object.tId(), ex);
			return false;
		}
	}

	/** Whether only events are sent that the account may see. */
	private boolean isRestricted() {
		return _account != null && !_method.isWithoutSecurity();
	}

	/**
	 * Calculates an event.
	 *
	 * @return <code>null</code>, if there is none.
	 */
	private Event event(EventSource<?> source, ObjectKey object, StreamPosition position, StreamPosition disclosed,
			Object... arguments) {
		try {
			Object content = source.content(_parameters, arguments);
			return content == null ? null : new Event(source.getName(), JSON.toString(content), position, disclosed);
		} catch (RuntimeException | StackOverflowError ex) {
			logFailure(source, object, ex);
			return null;
		}
	}

	private void logFailure(EventSource<?> source, ObjectKey object, Throwable failure) {
		String message = "No event '" + source.getName() + "' of " + this + " for the object " + object + ": "
			+ FailureMessages.scriptFailure(_parameters, failure);
		if (failure instanceof ReadDenied) {
			Logger.warn(message, EventStream.class);
		} else {
			Logger.error(message, failure, EventStream.class);
		}
	}

	private <T> T inContext(ComputationEx2<T, RuntimeException, RuntimeException> job) {
		return _account == null ? ThreadContext.inSystemContext(EventStream.class, job)
			: TLContextManager.inPersonContext(_account, job);
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static long sessionRevision() {
		return kb().getHistoryManager().getSessionRevision();
	}

	private long now() {
		return _streams.clock().millis();
	}

	private Intervals intervals() {
		return _streams.intervals();
	}

	@Override
	public String toString() {
		return "event stream '" + _method.getPath() + "'";
	}

	/** Limits the work of a step. */
	private static final class Budget {

		private final long _start = System.nanoTime();

		private int _events;

		private int _length;

		void add(List<Event> events, Event event) {
			if (event != null) {
				events.add(event);
				_events++;
				_length += event.data().length();
			}
		}

		boolean isExhausted() {
			return _events >= MAX_EVENTS || _length >= MAX_EVENT_LENGTH
				|| System.nanoTime() - _start > TimeUnit.MILLISECONDS.toNanos(MAX_STEP_DURATION);
		}

	}

}
