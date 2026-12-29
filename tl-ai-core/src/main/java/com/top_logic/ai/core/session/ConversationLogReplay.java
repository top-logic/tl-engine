/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.session;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.top_logic.ai.core.agent.environment.TurnContext;
import com.top_logic.ai.core.memory.ConversationMemory;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolReferenceContent;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.message.UserMessage;

/**
 * Rebuilds an LLM {@link Conversation} from a persisted {@link ConversationLog}.
 *
 * <p>Used when a session is loaded from the database to reconstruct the message
 * history that the LLM needs for context continuity.</p>
 */
public class ConversationLogReplay {

	private final List<Message> _messages = new ArrayList<>();

	private final List<ContentPart> _currentContent = new ArrayList<>();

	private final String _stopPartId;

	private boolean _stopped;

	/** Whether the turn being replayed has brought an answer of the model already. */
	private boolean _requested;

	private final ConversationFiles _files;

	private ConversationLogReplay(ConversationFiles files, String stopPartId) {
		_files = files;
		_stopPartId = stopPartId;
	}

	/**
	 * Makes the given memory hold exactly the conversation the log records.
	 *
	 * <p>What the memory held before is dropped, so the call also follows a log that lost turns.</p>
	 *
	 * @see #appendHistory(ConversationLog, Conversation)
	 */
	public static void rebuildMemory(ConversationLog log, ConversationMemory memory) {
		memory.replaceAll(replay(log, null));
	}

	/**
	 * Replays all completed turns from the log onto the end of the conversation.
	 *
	 * <p>The replayed messages are the ones the model was given and answered live - for a provider that
	 * signs its thinking, a history that differs from them is refused. User text parts become
	 * {@link UserMessage}s, each with the files that follow it, read from the
	 * {@link ConversationLog#files() files} of the conversation. Each of the {@link Turn#answers() answers} becomes one
	 * {@link AssistantMessage}, followed by the results of its tool calls; in a log that records no
	 * answers, the assistant text, thinking, and tool call parts are accumulated and flushed as
	 * {@link AssistantMessage}s. Completed, failed, denied and rolled-back tool calls produce
	 * {@link ToolResultMessage}s. A {@link Part.SystemEventType#SUBAGENT_RESULT},
	 * {@link Part.SystemEventType#CONTINUATION_REQUESTED} or
	 * {@link Part.SystemEventType#SKILLS_UNLOADED} system part becomes the
	 * {@link UserMessage} the run put in front of the model, and so does the
	 * {@link Part.TransactionPart#notice() notice} of a rollback. Parts that were
	 * {@link Turn#withdrawnParts() withdrawn} and parts
	 * that are not relevant to LLM context (approvals, other system events, transactions, etc.)
	 * are skipped.</p>
	 *
	 * <p>A {@link Part.CompactionPart} carrying a {@link CompactionSidecar} that still
	 * {@link CompactionSidecar#matches(List) matches} the history replayed up to it replaces
	 * that history with the messages the compaction produced - which is what keeps a
	 * reloaded session at its compacted size instead of the size it was compacted to escape.
	 * A sidecar that no longer matches, or that is missing because the log predates it, is
	 * ignored and the full history is replayed.</p>
	 */
	public static void appendHistory(ConversationLog log, Conversation conversation) {
		List<Message> messages = replay(log, null);
		// Appended as one range rather than message by message: the conversation copies its
		// whole list on every add.
		conversation.replaceRange(conversation.size(), conversation.size(), messages);
	}

	/**
	 * The message history a part sees: everything recorded in the log before it, replayed by
	 * the rules of {@link #appendHistory(ConversationLog, Conversation)}.
	 *
	 * <p>This is what a compaction's {@link CompactionSidecar} is fingerprinted against. It
	 * is computed from the log rather than from the live conversation on purpose: the reader
	 * has nothing but the log, so the writer must fingerprint exactly what the reader will
	 * reconstruct.</p>
	 *
	 * @param partId
	 *        The part to stop before. An unknown id yields the whole history.
	 */
	public static List<Message> replayedHistoryBefore(ConversationLog log, String partId) {
		return replay(log, partId);
	}

	/**
	 * The messages of the user a turn opens with, as every later replay of the turn gives them to the
	 * model: what a run adds to its conversation before it starts.
	 *
	 * @param log
	 *        The log of the turn, which knows the {@link ConversationLog#files() files} of the
	 *        conversation.
	 */
	public static List<Message> userMessages(ConversationLog log, Turn turn) {
		ConversationLogReplay replay = new ConversationLogReplay(log.files(), null);
		replay.replayUserParts(turn);
		return replay._messages;
	}

	private static List<Message> replay(ConversationLog log, String stopPartId) {
		ConversationLogReplay replay = new ConversationLogReplay(log.files(), stopPartId);
		for (Turn turn : log.turns()) {
			replay.replayTurn(turn);
			if (replay._stopped) {
				break;
			}
		}
		return replay._messages;
	}

	private void replayTurn(Turn turn) {
		_requested = false;

		// 1. Replay user parts.
		if (!replayUserParts(turn)) {
			return;
		}

		// 2. Process assistant parts. The parts of a recorded answer form one message, followed by
		// the results of its tool calls; parts of a transcript that records no answers are
		// accumulated, and flushed on every tool call.
		List<Part> parts = turn.assistantParts();
		List<List<String>> answers = turn.answers();
		Set<String> withdrawn = new HashSet<>(turn.withdrawnParts());
		boolean[] replayed = new boolean[parts.size()];
		int nextAnswer = 0;
		for (int i = 0; i < parts.size(); i++) {
			Part part = parts.get(i);
			if (stopAt(part, turn)) {
				return;
			}
			if (replayed[i] || withdrawn.contains(part.id())) {
				continue;
			}
			int answer = answerOf(part, answers, nextAnswer);
			if (answer >= 0) {
				flushAssistantMessage(turn);
				replayAnswer(turn, answers.get(answer), parts, i, replayed);
				nextAnswer = answer + 1;
				continue;
			}
			if (part instanceof Part.ToolCallPart tc) {
				if (tc.status() == Part.ToolCallStatus.RUNNING) {
					// Incomplete tool call — skip gracefully.
					continue;
				}
				_currentContent.add(contentOf(tc));
				flushAssistantMessage(turn);
				addToolResult(tc, rollbackNotice(parts, i) != null);
			} else if (part instanceof Part.TextPart || part instanceof Part.ThinkingPart) {
				_currentContent.add(contentOf(part));
			} else if (part instanceof Part.CompactionPart cp) {
				// A compaction is a message boundary: whatever it replaced ends here, so
				// pending content is flushed before the sidecar is weighed - both here and
				// in replayedHistoryBefore, which is what makes the two projections equal.
				flushAssistantMessage(turn);
				applySidecar(cp);
			} else if (part instanceof Part.SystemPart sp && isConversationContent(sp)) {
				// The system events that are conversation content rather than a note about the
				// run: their details are verbatim the text the run put in front of the model - a
				// finished subagent's result (#359), the request to continue after a reply that
				// said nothing (#677), a message from a subagent's lead. Replaying it as the same user message the live run
				// injected is what keeps a reloaded session saying what the live one said.
				flushAssistantMessage(turn);
				_messages.add(new UserMessage(sp.id(), sp.timestamp(),
					List.of(new TextContent(sp.details() == null ? "" : sp.details())), originOf(sp)));
			} else if (part instanceof Part.TransactionPart tx && tx.notice() != null) {
				// What the model was told after the results of the turn whose writes are void.
				flushAssistantMessage(turn);
				_messages.add(new UserMessage(tx.id(), tx.timestamp(),
					List.of(new TextContent(tx.notice())), UserMessage.Origin.FRAMEWORK));
			}
			// Skip: ApprovalPart, InteractionPart, other SystemParts, other TransactionParts,
			//        ErrorPart, DelegationPart
		}

		// 3. Flush remaining content as final assistant message.
		flushAssistantMessage(turn);
		if (!_requested) {
			// A turn whose only request failed: the block was placed when it was sent.
			TurnContext.place(_messages, turn.turnContext());
		}
	}

	/**
	 * Adds the messages of the user: one per text, with the files that follow the text. Files without a
	 * text before them are a message of attachments only.
	 *
	 * @return Whether the replay goes on after them.
	 */
	private boolean replayUserParts(Turn turn) {
		// Position of the message that takes the next file.
		int current = -1;
		for (Part part : turn.userParts()) {
			if (stopAt(part, turn)) {
				return false;
			}
			if (part instanceof Part.TextPart text) {
				current = _messages.size();
				_messages.add(userMessage(text, text.text()));
			} else if (part instanceof Part.FilePart file) {
				if (current < 0) {
					current = _messages.size();
					_messages.add(userMessage(file, null));
				}
				UserMessage message = (UserMessage) _messages.get(current);
				List<ContentPart> content = new ArrayList<>(message.content());
				content.add(AttachedFiles.content(_files, file));
				_messages.set(current, new UserMessage(message.id(), message.timestamp(), content, message.origin()));
			}
		}
		return true;
	}

	private static UserMessage userMessage(Part part, String text) {
		return new UserMessage(part.id(), part.timestamp(),
			List.of(new TextContent(text == null || text.isBlank() ? UserMessage.ATTACHMENTS_ONLY : text)));
	}

	/**
	 * The index of the first answer from the given one on that the part belongs to, or {@code -1}.
	 *
	 * <p>
	 * Searched forward from the last answer replayed, because some providers number the tool calls
	 * of every answer anew, so that the same id occurs in several of them.
	 * </p>
	 */
	private static int answerOf(Part part, List<List<String>> answers, int from) {
		for (int i = from; i < answers.size(); i++) {
			if (answers.get(i).contains(part.id())) {
				return i;
			}
		}
		return -1;
	}

	/**
	 * Adds one answer of the model as the message it was, and after it the results of its tool calls
	 * in the order of the calls.
	 *
	 * @param first
	 *        Index of the first recorded part of the answer.
	 * @param replayed
	 *        Marks the parts that are done; the ones of the answer are added.
	 */
	private void replayAnswer(Turn turn, List<String> partIds, List<Part> parts, int first, boolean[] replayed) {
		List<Integer> calls = new ArrayList<>();
		for (String partId : partIds) {
			for (int i = first; i < parts.size(); i++) {
				if (replayed[i] || !parts.get(i).id().equals(partId)) {
					continue;
				}
				replayed[i] = true;
				Part part = parts.get(i);
				if (part instanceof Part.ToolCallPart tc) {
					if (tc.status() == Part.ToolCallStatus.RUNNING) {
						// Incomplete tool call — skip gracefully.
						break;
					}
					calls.add(i);
				}
				_currentContent.add(contentOf(part));
				break;
			}
		}
		flushAssistantMessage(turn);
		for (int i : calls) {
			addToolResult((Part.ToolCallPart) parts.get(i), rollbackNotice(parts, i) != null);
		}
	}

	private static ContentPart contentOf(Part part) {
		if (part instanceof Part.TextPart text) {
			return new TextContent(text.originalText());
		}
		if (part instanceof Part.ThinkingPart thinking) {
			return new ThinkingContent(thinking.text(), thinking.continuityToken(), thinking.provider(),
				thinking.prefixFingerprint(), thinking.redacted());
		}
		if (part instanceof Part.ToolCallPart call) {
			// Arguments must be non-null, parseable JSON: no-argument tool calls are
			// recorded with empty args, which the persist/load round-trip turns into
			// null. Default those back to an empty JSON object.
			String argsJson = call.argsJson();
			return new ToolCall(call.id(), call.toolName(),
				argsJson == null || argsJson.isBlank() ? "{}" : argsJson);
		}
		throw new IllegalArgumentException("Not a part of a model's answer: " + part);
	}

	/**
	 * What the model was told when the transaction of the given call was rolled back, or
	 * {@code null} when it was committed or the model was told nothing.
	 */
	private static String rollbackNotice(List<Part> parts, int call) {
		for (Part part : parts.subList(call, parts.size())) {
			if (part instanceof Part.TransactionPart tx && tx.type() != Part.TransactionType.BEGAN) {
				return tx.notice();
			}
		}
		return null;
	}

	/** Who wrote the user message a system part of the conversation's content stands for. */
	private static UserMessage.Origin originOf(Part.SystemPart part) {
		return switch (part.eventType()) {
			case USER_MESSAGE -> UserMessage.Origin.USER;
			case LEAD_MESSAGE -> UserMessage.Origin.AGENT;
			default -> UserMessage.Origin.FRAMEWORK;
		};
	}

	private static boolean isConversationContent(Part.SystemPart part) {
		return part.eventType() == Part.SystemEventType.SUBAGENT_RESULT
			|| part.eventType() == Part.SystemEventType.CONTINUATION_REQUESTED
			|| part.eventType() == Part.SystemEventType.SKILLS_UNLOADED
			|| part.eventType() == Part.SystemEventType.LEAD_MESSAGE
			|| part.eventType() == Part.SystemEventType.USER_MESSAGE;
	}

	/**
	 * Whether the replay ends before the given part, flushing what it has if so.
	 */
	private boolean stopAt(Part part, Turn turn) {
		if (!part.id().equals(_stopPartId)) {
			return false;
		}
		flushAssistantMessage(turn);
		_stopped = true;
		return true;
	}

	private void applySidecar(Part.CompactionPart part) {
		CompactionSidecar sidecar = part.sidecar();
		if (sidecar == null || !sidecar.matches(_messages)) {
			return;
		}
		_messages.clear();
		_messages.addAll(AttachedFiles.resolve(_files, sidecar.replacementMessages()));
	}

	private void flushAssistantMessage(Turn turn) {
		if (_currentContent.isEmpty()) {
			return;
		}
		// The message answers a request, and the request carried what the host stated about this turn.
		TurnContext.place(_messages, turn.turnContext());
		_requested = true;
		_messages.add(new AssistantMessage(
			UUID.randomUUID().toString(), Instant.now(),
			List.copyOf(_currentContent), turn.cumulativeUsage(), "stop"));
		_currentContent.clear();
	}

	/**
	 * @param rollbackAnnounced
	 *        Whether a message of the conversation tells the model that the changes of a rolled-back
	 *        call are void.
	 */
	private void addToolResult(Part.ToolCallPart tc, boolean rollbackAnnounced) {
		Instant now = Instant.now();
		ToolState state;

		if (tc.status() == Part.ToolCallStatus.COMPLETED
			|| (tc.status() == Part.ToolCallStatus.ROLLED_BACK && rollbackAnnounced)) {
			// The log persists a tool result as text and the names of the tools it makes available, so
			// an image a tool showed live is not resent on reload, its caption remains. Deliberate —
			// the alternative is storing multi-megabyte payloads in every session log.
			String text = tc.result() != null ? tc.result() : "";
			state = new ToolState.Completed(text, now, now, false, null, -1,
				ToolReferenceContent.resultContent(text, tc.toolReferences()));
		} else if (tc.status() == Part.ToolCallStatus.FAILED) {
			state = new ToolState.Failed(
				tc.errorMessage() != null ? tc.errorMessage() : "", now, now);
		} else if (tc.status() == Part.ToolCallStatus.ROLLED_BACK) {
			// The tool ran and reported success, but the turn's transaction never persisted it, and
			// no message of the conversation says so.
			// Replaying it as a failure is what keeps the correction the model was given live from
			// being lost on a page reload - the alternative replays a green write for a change that
			// does not exist and lets the model cite it again.
			String reason = tc.errorMessage() != null ? tc.errorMessage() : "Unknown reason";
			state = new ToolState.Failed(
				"The data changes of this turn were rolled back and NOT persisted: " + reason
					+ " Anything this call reported as changed does not exist. If it also returned"
					+ " data you still need, read it again.",
				now, now);
		} else if (tc.status() == Part.ToolCallStatus.DENIED) {
			state = new ToolState.Failed(tc.denyReason() != null ? tc.denyReason() : "", now, now);
		} else {
			return;
		}

		_messages.add(new ToolResultMessage(
			UUID.randomUUID().toString(), now, tc.id(), tc.toolName(), state));
	}
}
