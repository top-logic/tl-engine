/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.history;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.ai.chat.api.messages.MessageFeedbackDto;
import com.top_logic.basic.Logger;
import com.top_logic.basic.LongID;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientModelFactory;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.cost.Money;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionSettings;
import com.top_logic.ai.core.execution.AgentExecutionStore.TurnRating;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.Turn;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;


/**
 * Chat-side access to persistent {@link AgentSession} objects (kind CHAT).
 *
 * <p>
 * Sessions and executions are stored through the {@link AgentExecutionStore}; the conversation
 * itself lives as the {@link Turn} objects of its runs, written by the agent runner while each run
 * goes on. This class merges the turns of the runs back into a single conversation for loading. Legacy <code>tl.ai.chat:ChatSession</code> blobs were migrated
 * eagerly at startup by a conversion service; that model and that service have since been removed
 * (tl-ai-core migration {@code Issue_230_remove_module_tl_ai_chat}).
 * </p>
 *
 * <p>
 * All methods require a TopLogic context bound on the calling thread; the chat servlet binds the
 * user's sub-session for the duration of the request.
 * </p>
 */
public class ChatHistoryService {

	/** KB table storing {@link AgentSession} objects. */
	private static final String SESSION_TABLE_NAME = "AgentSession";

	private static final String ATTR_TITLE = "title";

	private static final String ATTR_LAST_UPDATED = "lastUpdated";

	/** The rating of an answer the user liked, as the chat sends it. */
	public static final String RATING_UP = "up";

	/** The rating of an answer the user did not like, as the chat sends it. */
	public static final String RATING_DOWN = "down";

	private ChatHistoryService() {
		// Static utility class
	}

	/**
	 * Returns all chat sessions owned by the given person, sorted by <code>lastUpdated</code>
	 * descending.
	 */
	public static List<TLObject> getSessionsForUser(Person person) {
		if (person == null) {
			return Collections.emptyList();
		}
		try {
			return new ArrayList<>(store().sessionsForOwner(person, SessionKind.CHAT));
		} catch (RuntimeException ex) {
			Logger.error("Failed to get sessions: " + ex.getMessage(), ex, ChatHistoryService.class);
			return Collections.emptyList();
		}
	}

	/**
	 * Creates the draft of a new chat: a {@link TLObject#tTransient() transient}
	 * {@code tl.ai.execution:AgentSession}, which the first message sent into it stores.
	 *
	 * <p>
	 * The draft is no {@link AgentSession} in Java, since only stored objects have a wrapper.
	 * </p>
	 *
	 * @param owner
	 *        The account the chat belongs to.
	 * @param subject
	 *        What the chat is about, <code>null</code> for nothing.
	 */
	public static TLObject newDraft(Person owner, TLObject subject) {
		TLObject draft = TransientModelFactory.createTransientObject(TlAiExecutionFactory.getAgentSessionType());
		draft.tUpdate(TlAiExecutionFactory.getKindAgentSessionAttr(),
			TlAiExecutionFactory.getCHATSessionKindClassifier());
		draft.tUpdate(TlAiExecutionFactory.getOwnerAgentSessionAttr(), owner);
		draft.tUpdate(TlAiExecutionFactory.getSubjectAgentSessionAttr(), subject);
		draft.tUpdate(TlAiExecutionFactory.getCreatedAtAgentSessionAttr(), new Date());
		return draft;
	}

	/**
	 * Creates a new chat session with the given owner, which runs with {@link ApprovalMode#MANUAL}.
	 *
	 * @return the created session object, or null on failure.
	 */
	public static TLObject createSession(String title, Person owner) {
		return createSession(title, owner, ApprovalMode.MANUAL);
	}

	/**
	 * Creates a new chat session with the given owner, which runs with the given approval mode.
	 *
	 * <p>
	 * A mode chosen before the chat exists - by the user before the first send, or by a scheduled
	 * task - is stored in the transaction that creates the chat.
	 * </p>
	 *
	 * @return the created session object, or null on failure.
	 */
	public static TLObject createSession(String title, Person owner, ApprovalMode mode) {
		try {
			return store().createSession(SessionKind.CHAT, owner, title, mode);
		} catch (RuntimeException ex) {
			Logger.error("Failed to create chat session: " + ex.getMessage(), ex, ChatHistoryService.class);
			return null;
		}
	}

	/**
	 * Creates a new chat session with the given owner and approval mode, about the given subject.
	 *
	 * <p>
	 * The subject is written before the session is returned, so that the first message sent into it
	 * is already answered by whatever the subject decides - a
	 * {@link com.top_logic.ai.chat.backend.ConversationBackend} resolved from it.
	 * </p>
	 *
	 * @param subject
	 *        What the chat is about, <code>null</code> for nothing.
	 * @return the created session object, or null on failure.
	 */
	public static TLObject createSession(String title, Person owner, ApprovalMode mode, TLObject subject) {
		TLObject session = createSession(title, owner, mode);
		if (session != null && subject != null) {
			store().setSubject((AgentSession) session, subject);
		}
		return session;
	}

	/**
	 * Stores whether the tool calls of a chat ask for the user's approval, see
	 * {@link AgentExecutionStore#setApprovalMode(AgentSession, ApprovalMode)}. Best-effort: a failure
	 * is logged.
	 */
	public static void setApprovalMode(TLObject session, ApprovalMode mode) {
		if (!(session instanceof AgentSession chat)) {
			return;
		}
		try {
			store().setApprovalMode(chat, mode);
		} catch (RuntimeException ex) {
			Logger.error("Failed to save the approval mode of a chat: " + ex.getMessage(), ex,
				ChatHistoryService.class);
		}
	}

	/**
	 * Stores the settings of a chat a window writes back, see
	 * {@link AgentExecutionStore#saveSettings(AgentSession, SessionSettings)}. Best-effort: a failure
	 * is logged.
	 */
	public static void saveSettings(TLObject session, SessionSettings settings) {
		if (!(session instanceof AgentSession chat)) {
			return;
		}
		try {
			store().saveSettings(chat, settings);
		} catch (RuntimeException ex) {
			Logger.error("Failed to save the settings of a chat: " + ex.getMessage(), ex,
				ChatHistoryService.class);
		}
	}

	/**
	 * Updates the title of a chat session.
	 */
	public static void updateTitle(TLObject session, String newTitle) {
		try {
			store().updateTitle((AgentSession) session, newTitle);
		} catch (RuntimeException ex) {
			Logger.error("Failed to update chat session title: " + ex.getMessage(), ex,
				ChatHistoryService.class);
		}
	}

	/**
	 * Updates the title of a chat session, but only while it carries the expected one.
	 *
	 * @return Whether the title was written.
	 * @see AgentExecutionStore#replaceTitle(AgentSession, String, String)
	 */
	public static boolean replaceTitle(TLObject session, String expectedTitle, String newTitle) {
		try {
			return store().replaceTitle((AgentSession) session, expectedTitle, newTitle);
		} catch (RuntimeException ex) {
			Logger.error("Failed to update chat session title: " + ex.getMessage(), ex,
				ChatHistoryService.class);
			return false;
		}
	}

	/**
	 * Deletes a chat session including all recorded executions, tasks and interactions.
	 */
	public static void deleteSession(TLObject session) {
		try {
			store().deleteSession((AgentSession) session);
		} catch (RuntimeException ex) {
			Logger.error("Failed to delete chat session: " + ex.getMessage(), ex, ChatHistoryService.class);
		}
	}

	/**
	 * Drops the recorded tail of a session's conversation.
	 *
	 * @param session
	 *        the session to truncate
	 * @param keepTurns
	 *        how many turns to keep, counted from the start
	 * @param keepFiles
	 *        the identifiers of the files of removed messages that are not deleted, because the
	 *        message that takes the place of a removed one has them
	 * @return how many turns were removed
	 * @throws RuntimeException
	 *         if the conversation could not be truncated; nothing is removed then
	 * @see com.top_logic.ai.core.execution.AgentExecutionStore#truncateConversation(AgentSession, int, Set)
	 */
	public static int truncateConversation(TLObject session, int keepTurns, Set<String> keepFiles) {
		return store().truncateConversation((AgentSession) session, keepTurns, keepFiles);
	}

	/**
	 * What the history of a conversation knows about one of its recorded runs.
	 *
	 * @param agentName
	 *        The name of the agent that ran; <code>null</code> if not recorded.
	 * @param startedAt
	 *        When the run started - when its {@link com.top_logic.ai.core.agent.event.AgentEvent.RunStarted}
	 *        was recorded, which is after whatever the run's producer did before (starting an
	 *        external process, say); <code>null</code> if not recorded.
	 * @param endedAt
	 *        When the run's end was recorded; <code>null</code> for a run that has not ended.
	 * @param cost
	 *        What the run cost, in US dollars; <code>null</code> if it reported no cost.
	 * @param usage
	 *        The tokens the run consumed; <code>null</code> if it reported no consumption.
	 */
	public record RecordedRun(String agentName, Date startedAt, Date endedAt, Money cost, TokenUsage usage) {
		// Pure data.
	}

	/**
	 * The recorded runs of a conversation, by the ID of the last turn each of them wrote. A
	 * subagent's run, and a run that wrote no turn, are not included.
	 */
	public static Map<String, RecordedRun> recordedRuns(TLObject session) {
		Map<String, RecordedRun> result = new HashMap<>();
		try {
			for (AgentExecution execution : store().executionsOf((AgentSession) session)) {
				if (execution.getParentExecution() != null) {
					continue;
				}
				List<Turn> turns = store().turnsOf(execution);
				if (!turns.isEmpty()) {
					Double cost = execution.getCost();
					TokenUsage usage = AgentExecutionStore.usageOf(execution);
					result.put(turns.get(turns.size() - 1).getTurnId(), new RecordedRun(execution.getAgentName(),
						execution.getStartedAt(), execution.getEndedAt(), cost == null ? null : new Money(cost.doubleValue(), Money.USD),
						usage.equals(TokenUsage.EMPTY) ? null : usage));
				}
			}
		} catch (RuntimeException ex) {
			Logger.error("Failed to read the runs of a conversation: " + ex.getMessage(), ex,
				ChatHistoryService.class);
		}
		return result;
	}

	/**
	 * Loads the session's full conversation as a single {@code PersistedConversationV2} JSON
	 * blob, merged from the recorded turns of its runs in run order.
	 *
	 * @return the merged conversation JSON, or null if the session has no recorded turns.
	 */
	public static String loadConversationJson(TLObject session) {
		try {
			List<PersistedTurn> merged = new ArrayList<>();
			for (AgentExecution execution : store().executionsOf((AgentSession) session)) {
				// Only top-level runs belong to the main chat stream. Sub-agent runs are recorded
				// as child executions (parentExecution set) with turns of their own; merging them
				// here would splice a sub-agent's internal turns inline into the chat. They are
				// surfaced separately via the background-tasks panel (execution transcript
				// endpoint).
				if (execution.getParentExecution() != null) {
					continue;
				}
				merged.addAll(store().readTurns(execution));
			}
			if (merged.isEmpty()) {
				return null;
			}
			return ConversationLogSerializer.dtosToJson(merged);
		} catch (RuntimeException ex) {
			Logger.error("Failed to load conversation: " + ex.getMessage(), ex, ChatHistoryService.class);
			return null;
		}
	}

	/**
	 * Returns the title of a session.
	 */
	public static String getTitle(TLObject session) {
		try {
			return (String) session.tValueByName(ATTR_TITLE);
		} catch (Exception ex) {
			Logger.error("Failed to get session title: " + ex.getMessage(), ex, ChatHistoryService.class);
			return null;
		}
	}

	/**
	 * Notes that a window of the owner shows the given chat now, see
	 * {@link AgentExecutionStore#markNewsSeen(AgentSession)}: only a subagent result the owner has
	 * not seen yet writes anything. Best-effort: a failure is logged.
	 *
	 * @see #newsSeen(AgentSession)
	 */
	public static void markSeen(TLObject session) {
		if (!(session instanceof AgentSession chat)) {
			return;
		}
		try {
			store().markNewsSeen(chat);
		} catch (RuntimeException ex) {
			Logger.error("Failed to note that a chat was seen: " + ex.getMessage(), ex, ChatHistoryService.class);
		}
	}

	/**
	 * When the owner last saw what a subagent of the given chat finished; <code>null</code> if never.
	 *
	 * @see #markSeen(TLObject)
	 */
	public static Date newsSeen(AgentSession session) {
		return session.getNewsSeen();
	}

	/**
	 * What the recorded runs of the given chat consumed together, see
	 * {@link AgentExecutionStore#conversationUsage(AgentSession)}.
	 */
	public static TokenUsage tokenUsage(TLObject session) {
		return store().conversationUsage((AgentSession) session);
	}

	/**
	 * Every rating of the given chat, in turn order.
	 *
	 * <p>
	 * A turn is named by its zero-based index in the conversation, the turns of its top-level runs in
	 * the order the runs started - the order the chat shows them in.
	 * </p>
	 */
	public static List<MessageFeedbackDto> feedback(TLObject session) {
		List<MessageFeedbackDto> result = new ArrayList<>();
		try {
			List<Turn> turns = store().conversationTurns((AgentSession) session);
			for (int index = 0, cnt = turns.size(); index < cnt; index++) {
				Turn turn = turns.get(index);
				TurnRating rating = AgentExecutionStore.ratingOf(turn);
				if (rating == null) {
					continue;
				}
				String note = turn.getRatingNote();
				Date ratedAt = turn.getRatedAt();
				result.add(MessageFeedbackDto.create()
					.setTurnIndex(index)
					.setRating(rating == TurnRating.UP ? RATING_UP : RATING_DOWN)
					.setNote(note == null ? "" : note)
					.setRecordedAt(ratedAt == null ? "" : DateTimeFormatter.ISO_INSTANT.format(ratedAt.toInstant())));
			}
		} catch (RuntimeException ex) {
			Logger.error("Failed to read the ratings of a chat: " + ex.getMessage(), ex, ChatHistoryService.class);
		}
		return result;
	}

	/**
	 * Records, changes or withdraws the rating of one answer of a chat.
	 *
	 * @param session
	 *        The chat.
	 * @param turnIndex
	 *        The zero-based index of the rated turn, see {@link #feedback(TLObject)}.
	 * @param rating
	 *        {@link #RATING_UP} or {@link #RATING_DOWN}; anything else withdraws an earlier rating.
	 * @param note
	 *        Free text the user added, or <code>null</code>.
	 * @return Whether the chat has a recorded turn of that index.
	 */
	public static boolean rate(TLObject session, int turnIndex, String rating, String note) {
		List<Turn> turns = store().conversationTurns((AgentSession) session);
		if (turnIndex < 0 || turnIndex >= turns.size()) {
			return false;
		}
		TurnRating value = RATING_UP.equals(rating) ? TurnRating.UP : RATING_DOWN.equals(rating) ? TurnRating.DOWN : null;
		store().rateTurn(turns.get(turnIndex), value, note);
		return true;
	}

	/**
	 * Returns the last updated date of a session.
	 */
	public static Date getLastUpdated(TLObject session) {
		try {
			return (Date) session.tValueByName(ATTR_LAST_UPDATED);
		} catch (Exception ex) {
			Logger.error("Failed to get last updated: " + ex.getMessage(), ex, ChatHistoryService.class);
			return null;
		}
	}

	/**
	 * Finds a session by its {@link KnowledgeObject} ID, if the given person may perform the given
	 * operation on it.
	 *
	 * <p>
	 * The lookup every request-handling path must use. Session IDs are small sequential integers, so
	 * an ID taken from a request body names another account's chat as easily as the caller's own;
	 * anything that acts on it - and the three that remove turns above all - has to establish first
	 * that the caller may. Whether the caller may is decided by the model-based security alone
	 * ({@link ModelAccessRights#isAllowed(Person, TLObject, BoundCommandGroup)}):
	 * {@link SimpleBoundCommandGroup#READ} for showing a chat, {@link SimpleBoundCommandGroup#WRITE}
	 * for everything that changes it.
	 * </p>
	 *
	 * @param objectId
	 *        the string representation of the object ID
	 * @param person
	 *        the person acting; {@code null} may do nothing
	 * @param operation
	 *        the operation the person is about to perform on the session
	 * @return the session, or {@code null} when it does not exist or the person may not perform the
	 *         operation on it
	 * @see #findAnySessionById(String)
	 */
	public static TLObject findAccessibleSession(String objectId, Person person, BoundCommandGroup operation) {
		if (person == null) {
			return null;
		}
		TLObject session = findAnySessionById(objectId);
		return session != null && isAllowed(person, session, operation) ? session : null;
	}

	/**
	 * Whether the given person may perform the given operation on the given session, as the
	 * model-based security decides.
	 *
	 * @param person
	 *        the person acting; {@code null} may do nothing
	 * @see #findAccessibleSession(String, Person, BoundCommandGroup)
	 */
	public static boolean isAllowed(Person person, TLObject session, BoundCommandGroup operation) {
		if (person == null || session == null) {
			return false;
		}
		return ModelAccessRights.getInstance().isAllowed(person, session, operation);
	}

	/**
	 * Finds an {@link AgentSession} by its {@link KnowledgeObject} ID, no matter whose it is.
	 *
	 * <p>
	 * Named for what it does, because what it does is dangerous: it hands out any user's chat to
	 * whoever knows its number, and the numbers are small sequential integers. Twice already a
	 * request-handling path reached for the short name and got the unguarded lookup; nothing that
	 * acts on an ID a request supplied may call this. It is left for callers that have no requester
	 * to check against at all - a migration, a background job started by the system.
	 * </p>
	 *
	 * @param objectId
	 *        the string representation of the object ID.
	 * @return the session object, or null if not found.
	 * @see #findAccessibleSession(String, Person, BoundCommandGroup)
	 */
	public static TLObject findAnySessionById(String objectId) {
		if (objectId == null || objectId.isEmpty()) {
			return null;
		}
		long id;
		try {
			// Handle both plain numbers ("9002") and TLID format ("ID(9002)")
			String numStr = objectId;
			if (numStr.startsWith("ID(") && numStr.endsWith(")")) {
				numStr = numStr.substring(3, numStr.length() - 1);
			}
			id = Long.parseLong(numStr);
		} catch (NumberFormatException ex) {
			return null; // Invalid ID format from client — not a server error
		}
		try {
			KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
			KnowledgeObject ko = kb.getKnowledgeObject(SESSION_TABLE_NAME, LongID.valueOf(id));
			if (ko != null) {
				return ko.getWrapper();
			}
			return null;
		} catch (Exception ex) {
			Logger.error("Failed to find chat session " + objectId + ": " + ex.getMessage(), ex,
				ChatHistoryService.class);
			return null;
		}
	}

	private static AgentExecutionStore store() {
		return AgentExecutionStore.getInstance();
	}
}
