/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.function.BiConsumer;

import com.top_logic.ai.chat.api.AccountRuns;
import com.top_logic.ai.chat.api.ApprovalChoice;
import com.top_logic.ai.chat.api.ConversationFrames;
import com.top_logic.ai.chat.api.ChatTranscripts;
import com.top_logic.ai.chat.api.MessageFiles;
import com.top_logic.ai.chat.api.DtoMapper;
import com.top_logic.ai.chat.api.RunStateFrame;
import com.top_logic.ai.chat.api.SendRefusal;
import com.top_logic.ai.chat.api.messages.AttachmentUploadReply;
import com.top_logic.ai.chat.api.messages.CancelReply;
import com.top_logic.ai.chat.api.messages.ChatSendReply;
import com.top_logic.ai.chat.api.messages.MessageFileDto;
import com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse;
import com.top_logic.ai.chat.api.messages.ChatStatusReply;
import com.top_logic.ai.chat.api.messages.PromptImprovedEvent;
import com.top_logic.ai.chat.api.messages.SessionDeleteReply;
import com.top_logic.ai.chat.api.messages.DraftEvent;
import com.top_logic.ai.chat.api.messages.ElicitationReply;
import com.top_logic.ai.chat.api.messages.SignInStartReply;
import com.top_logic.ai.chat.api.messages.ConversationSnapshot;
import com.top_logic.ai.chat.api.messages.SubagentMessageReply;
import com.top_logic.ai.chat.backend.AttachmentPolicy;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.ConversationBackend;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.chat.layout.ChatThreads;
import com.top_logic.ai.chat.layout.ChatState;
import com.top_logic.ai.chat.layout.ChatTitles;
import com.top_logic.ai.chat.layout.PendingInteractionRegistry;
import com.top_logic.ai.chat.layout.PromptImprovementProcessor;
import com.top_logic.ai.chat.layout.PromptImprovementProcessor.PromptImprovementException;
import com.top_logic.ai.chat.layout.ChatAttachments;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.ai.chat.layout.PromptImprovements;
import com.top_logic.ai.chat.layout.RunOrigin;
import com.top_logic.ai.chat.layout.WelcomeName;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.layout.react.scripting.WindowAccess;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.basic.Logger;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.react.DataProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ReactParam;
import com.top_logic.layout.react.control.common.UtcOffsets;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.ElicitationRequest;
import com.top_logic.ai.core.citation.ArchivedPageView;
import com.top_logic.ai.core.citation.PageArchive;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.execution.model.ArchivedPage;
import com.top_logic.ai.core.limits.RunLimits;
import com.top_logic.ai.core.screenshots.ScreenshotService;
import com.top_logic.ai.core.screenshots.model.Screenshot;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;

import de.haumacher.msgbuf.data.DataObject;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;


/**
 * Base class of the controls of the chat elements that join a conversation's browser store - a
 * {@code <chat-conversation>}, a {@code <chat-dock>}, a {@code <chat-sources>}.
 *
 * <p>
 * The conversation a control shows is the {@code tl.ai.execution:AgentSession} on its {@code input}
 * channel: a stored one, or a {@link TLObject#tTransient() transient} one for a new conversation,
 * which its first message stores - the send then writes the stored one onto the channel. Every
 * such control writes the bootstrap the store is built from, and reads who is signed in and the
 * language again on every render ({@link #writeRenderState(java.util.function.BiConsumer)}).
 * </p>
 *
 * <p>
 * While it is displayed, every such control observes the {@link ConversationRuntime} of the
 * conversation it shows ({@link ConversationFrames}), also when the channel names another one, and
 * delivers what the runs of the conversation do as its own
 * transient state: batches of frames under {@link #STATE_FRAMES}, numbered one after the other.
 * Its full state carries the conversation as it stands, with the number of the last batch
 * delivered before ({@link #STATE_CONVERSATION}), so a browser that shows the snapshot and applies
 * the batches after it misses nothing and shows nothing twice - after a reload, a reconnect, a
 * re-render. A control that shows only part of a run names the frames it reads
 * ({@link #observedFrames()}) and whether it shows the transcript ({@link #showsTranscript()}).
 * </p>
 *
 * <p>
 * The text a user has not sent yet and the files attached to it belong to the conversation and the
 * account ({@link ConversationRuntime#draft(Person)}, {@link ConversationRuntime#attachments(Person)}):
 * every place of the account that shows the conversation shows them, also after a reload or when
 * the place is built anew. The snapshot carries them, a {@link ConversationFrames#DRAFT} frame tells
 * of a change made elsewhere, and the browser writes the text with {@link #CMD_SET_DRAFT}.
 * </p>
 *
 * <p>
 * Every one of them answers the commands the browser sends about the
 * conversation: deleting a chat of the account ({@link #CMD_DELETE_SESSION}), the unsent text
 * ({@link #CMD_SET_DRAFT}), sending ({@link #CMD_SEND}, {@link #CMD_EDIT_SEND},
 * {@link #CMD_REGENERATE}), answering and stopping runs and subagents ({@link #CMD_RESPOND},
 * {@link #CMD_CANCEL}, {@link #CMD_MESSAGE_SUBAGENT}, {@link #CMD_CANCEL_SUBAGENT}), the
 * auto-approve switch ({@link #CMD_SET_APPROVAL_MODE}), ratings ({@link #CMD_RATE}) and the prompt
 * improver ({@link #CMD_IMPROVE_PROMPT}); and it serves
 * what the browser reads ({@link #getDownloadData(String)}) from the {@code /react-api/data}
 * endpoint of the control: a chat's transcript under a key {@link #DATA_SESSION} or
 * {@link #DATA_SUBAGENT}, the run state of the chat on screen under {@link #DATA_RUN_STATE}, a file
 * of a message under {@link #DATA_FILE}, a screenshot under {@link #DATA_SCREENSHOT} and an archived
 * web page under {@link #DATA_ARCHIVED_PAGE}. Every one of them is checked against the acting account: a
 * chat of another account and an id that names nothing are answered alike.
 * </p>
 */
public abstract class ChatControl extends ReactControl implements DataProvider, UploadHandler {

	/**
	 * Transient state key of a batch of frames: an object with the number of the batch and the
	 * frames, see {@link ConversationFrames.Batch}.
	 */
	public static final String STATE_FRAMES = "frames";

	/**
	 * State key of the conversation the control shows, a {@link ConversationSnapshot} taken whenever
	 * the full state is written.
	 */
	public static final String STATE_CONVERSATION = "conversation";

	/**
	 * Transient state key of the result of a prompt improvement this control started, a
	 * {@link PromptImprovedEvent}, see {@link #CMD_IMPROVE_PROMPT}.
	 */
	public static final String STATE_PROMPT_IMPROVED = "promptImproved";

	/**
	 * Command that stores the text the user has not sent yet in the conversation the control shows,
	 * for the account: every other place of the account that shows the conversation gets it as a
	 * {@link ConversationFrames#DRAFT} frame.
	 *
	 * <p>
	 * Takes {@link #ARG_TEXT}; answers nothing. Ignored without a conversation and for a window
	 * nobody is signed in to.
	 * </p>
	 */
	public static final String CMD_SET_DRAFT = "setDraft";

	/**
	 * Command that deletes a chat the account may write, with everything recorded in it.
	 *
	 * <p>
	 * Takes {@link #ARG_SESSION_ID}; answered with a {@link SessionDeleteReply}. The chat lists of
	 * the account's windows follow the deletion by themselves, see {@link SessionListWatch}.
	 * </p>
	 */
	public static final String CMD_DELETE_SESSION = "deleteSession";

	/** Argument of {@link #CMD_DELETE_SESSION} and of the commands about a chat: the chat's id. */
	public static final String ARG_SESSION_ID = "sessionId";




	/**
	 * First part of the data key of a chat's transcript: {@code session/<session id>}.
	 *
	 * @see #getDownloadData(String)
	 * @see ChatTranscripts#sessionDetail(ConversationRuntime, Person, String)
	 */
	public static final String DATA_SESSION = "session";

	/**
	 * First part of the data key of the run state of a chat: {@code run-state/<session id>}, the
	 * {@link RunStateFrame} of the chat the control shows - with the costs of its subagents, which
	 * their frames do not carry.
	 *
	 * @see #getDownloadData(String)
	 */
	public static final String DATA_RUN_STATE = "run-state";

	/**
	 * First part of the data key of a subagent's transcript: {@code subagent/<subagent id>}, or
	 * {@code subagent/<subagent id>/<run id>} for a subagent whose card names its recorded run.
	 *
	 * @see #getDownloadData(String)
	 * @see ChatTranscripts#subagentTranscript(ConversationRuntime, Person, String, String)
	 */
	public static final String DATA_SUBAGENT = "subagent";

	/**
	 * First part of the data key of a screenshot: {@code screenshot/<screenshot id>}.
	 *
	 * <p>
	 * The chat shows a Markdown image whose address ends in a
	 * {@link ScreenshotService#reference(String) screenshot reference} with the picture read under
	 * this key.
	 * </p>
	 *
	 * @see #getDownloadData(String)
	 */
	public static final String DATA_SCREENSHOT = "screenshot";

	/**
	 * First part of the data key of the copy of a web page an agent run read:
	 * {@code archived-page/<handle>}.
	 *
	 * <p>
	 * The footnote of a web source opens it from the handle its
	 * {@link PageArchive#reference(String) reference} names.
	 * </p>
	 *
	 * @see #getDownloadData(String)
	 * @see ArchivedPageView
	 */
	public static final String DATA_ARCHIVED_PAGE = "archived-page";

	/**
	 * First part of the data key of a file of a message: {@code file/<file id>}, with the
	 * {@link MessageFileDto#getFileId() id} the message names its file by.
	 *
	 * @see #getDownloadData(String)
	 * @see #isAttachment(String, BinaryData)
	 */
	public static final String DATA_FILE = "file";

	/**
	 * Separator of the parts of a data key; each part after the first is URL-encoded.
	 */
	public static final String DATA_KEY_SEPARATOR = "/";

	/** State entry of {@link #writeRenderState}: whether somebody is signed in. */
	public static final String STATE_AUTHENTICATED = "authenticated";

	/** State entry of {@link #writeRenderState}: the name of the signed-in account. */
	public static final String STATE_USER_NAME = "userName";

	/** State entry of {@link #writeRenderState}: the first name the greeting uses. */
	public static final String STATE_WELCOME_NAME = "welcomeName";

	/** State entry of {@link #writeRenderState}: the language tag of the session. */
	public static final String STATE_LANGUAGE = "language";

	/** State entry of {@link #writeRenderState}: the person's last auto-approve choice. */
	public static final String STATE_APPROVAL_MODE = "approvalMode";

	/**
	 * The earliest time a chat shows in the time zone of the account: no conversation with a language
	 * model is older.
	 */
	private static final Instant EARLIEST_TIME = Instant.parse("2020-01-01T00:00:00Z");

	/** The {@link #STATE_USER_NAME} of a window nobody is signed in to. */
	private static final String DEFAULT_USER_NAME = "User";

	/**
	 * Command that sends a message in the conversation: into the chat {@link #ARG_SESSION_ID} names,
	 * or into a chat the send creates when it names none.
	 *
	 * <p>
	 * Takes {@link #ARG_TEXT} and the turn settings {@link #ARG_AGENT}, {@link #ARG_MODEL},
	 * {@link #ARG_MCP_OVERRIDE}, {@link #ARG_MCP_SERVERS}, {@link #ARG_EFFORT} and
	 * {@link #ARG_APPROVAL_MODE}; a send that creates its chat titles it after the
	 * message ({@link ChatTitles#provisional(String)}). The message carries the files attached in the
	 * chat it names, or in the chat not yet created when it names none
	 * ({@link #handleUpload(DisplayContext, Collection)})
	 * and is told what the page states about the situation ({@link ChatWindowOffers#facts()}).
	 * </p>
	 *
	 * <p>
	 * Answered with a {@link ChatSendReply}: what became of the request, the reason of a refusal,
	 * and for a message that went the chat it went to and what that chat supports. A chat the send
	 * created and could not send into is deleted again.
	 * </p>
	 */
	public static final String CMD_SEND = "send";

	/**
	 * Command that drops a turn of a chat and everything after it, and sends the edited message in
	 * its place - in one command, so that no other command of the window can come between the two.
	 *
	 * <p>
	 * Takes {@link #ARG_SESSION_ID}, {@link #ARG_FROM_TURN}, {@link #ARG_KEEP_FILES} and the arguments
	 * of {@link #CMD_SEND}. The text may be empty when the message keeps a file. Nothing is dropped from
	 * a send that is refused or fails. Answered like {@link #CMD_SEND}, plus the
	 * number of {@link ChatSendReply#getRemovedTurns() dropped turns}.
	 * </p>
	 */
	public static final String CMD_EDIT_SEND = "editSend";

	/**
	 * Command that answers the last message of a chat again: the last turn is dropped and its message
	 * sent once more, with its files.
	 *
	 * <p>
	 * Takes {@link #ARG_SESSION_ID} and the turn settings of {@link #CMD_SEND}. Answered with a
	 * {@link ChatSendReply}, which carries the number of dropped turns and the message sent again.
	 * A regenerate that is refused or fails drops nothing.
	 * </p>
	 */
	public static final String CMD_REGENERATE = "regenerate";

	/**
	 * Command that takes one file off the message being written in a chat session; takes
	 * {@link #ARG_ATTACHMENT_ID} and {@link #ARG_SESSION_ID} (empty for the conversation the next
	 * send creates).
	 */
	public static final String CMD_REMOVE_ATTACHMENT = "removeAttachment";

	/** Argument of {@link #CMD_SEND}: the message. */
	public static final String ARG_TEXT = "text";

	/**
	 * Optional argument of {@link #CMD_SET_DRAFT}: the {@link ConversationRuntime#key() key} of the
	 * conversation the text was typed in. A report for another conversation than the one shown now
	 * - one that crossed a switch of the conversation - is ignored.
	 */
	public static final String ARG_KEY = "key";

	/** Argument of {@link #CMD_SEND}: the agent of the turn; empty runs the account's entry point. */
	public static final String ARG_AGENT = "agent";

	/** Argument of {@link #CMD_SEND}: the model of the turn; empty keeps the agent's. */
	public static final String ARG_MODEL = "model";

	/**
	 * Argument of {@link #CMD_SEND}: whether {@link #ARG_MCP_SERVERS} replace the agent's configured
	 * MCP servers for the turn.
	 */
	public static final String ARG_MCP_OVERRIDE = "mcpOverride";

	/** Argument of {@link #CMD_SEND}: the MCP servers of the turn, see {@link #ARG_MCP_OVERRIDE}. */
	public static final String ARG_MCP_SERVERS = "mcpServers";

	/** Argument of {@link #CMD_SEND}: how hard the model may think; empty keeps the agent's. */
	public static final String ARG_EFFORT = "effort";

	/**
	 * Argument of {@link #CMD_SEND}: the position of the auto-approve switch at the send, an
	 * {@link ApprovalMode} name; the turn runs with it. Empty keeps the chat's stored mode.
	 */
	public static final String ARG_APPROVAL_MODE = "approvalMode";

	/** Argument of {@link #CMD_EDIT_SEND}: the zero-based index of the first turn to drop. */
	public static final String ARG_FROM_TURN = "fromTurn";

	/**
	 * Argument of {@link #CMD_EDIT_SEND}: the {@link Part.FilePart#fileId() identifiers} of the files of
	 * the edited message that stay with it, the others are deleted. Without the argument, all files stay.
	 * An identifier of anything but a file of this message refuses the command.
	 */
	public static final String ARG_KEEP_FILES = "keepFiles";

	/** Argument of {@link #CMD_REMOVE_ATTACHMENT}: the id of the file. */
	public static final String ARG_ATTACHMENT_ID = "attachmentId";

	/**
	 * Form part of an upload ({@link #handleUpload(DisplayContext, Collection)}): the id of the chat
	 * session the files are attached in, empty or absent for the conversation the next send creates.
	 */
	public static final String UPLOAD_SESSION_PART = "sessionId";







	/** {@link ChatSendReply#getStatus()}: the message went, a run answers it. */
	public static final String STATUS_PROCESSING = "processing";

	/** {@link ChatSendReply#getStatus()}: the chat is answering something else. */
	public static final String STATUS_BUSY = "busy";

	/**
	 * {@link ChatSendReply#getStatus()}: the acting account may not make this request - e.g. it may
	 * read the chat but not change it -, or the chat's answerer does not support it;
	 * {@link ChatSendReply#getReason()} says which.
	 */
	public static final String STATUS_FORBIDDEN = "forbidden";

	/**
	 * {@link ChatSendReply#getStatus()}: this installation has no room for the run right now;
	 * {@link ChatSendReply#getReason()} says so. Distinct from {@link #STATUS_BUSY}, which is about
	 * this chat, and from {@link #STATUS_ERROR}: the user may try again in a moment.
	 */
	public static final String STATUS_REJECTED = "rejected";

	/**
	 * {@link ChatSendReply#getStatus()}: the request names something there is none of - a chat the
	 * account may not read answered exactly like one that does not exist, or an agent or a model
	 * of a name there is none of.
	 */
	public static final String STATUS_NOT_FOUND = "notFound";

	/**
	 * {@link ChatSendReply#getStatus()}: nothing was sent - an empty message, nothing to answer
	 * again.
	 */
	public static final String STATUS_ERROR = "error";

	/**
	 * {@link ChatSendReply#getStatus()}: nothing is sent yet, the user is asked about unsaved changes
	 * first. The message stays in the composer until the answer, and is sent with it.
	 */
	public static final String STATUS_ASKED = "asked";

	/**
	 * Command that answers an approval or a question a run of the account waits for, whichever of
	 * the account's windows started the run (#393).
	 *
	 * <p>
	 * Takes {@link #ARG_REQUEST_ID}, {@link #ARG_RESPONSE}, and for an approval {@link #ARG_COMMENT},
	 * for a choice question {@link #ARG_OWN_WORDS}. The answer comes the way
	 * {@link AccountRuns#ANSWERED_IN_CHAT}.
	 * Answered with {@link ChatStatusReply#getStatus()}: {@link #STATUS_OK}, or {@link
	 * #STATUS_IGNORED} when no run of the account waits for the request - which a request of
	 * another account is answered with too.
	 * </p>
	 *
	 * @see AccountRuns#respond(Person, String, String, String, String, String)
	 */
	public static final String CMD_RESPOND = "respond";

	/**
	 * Command that signs the account in at an MCP server with a token, for a sign-in a run of the
	 * account waits for.
	 *
	 * <p>
	 * Takes {@link #ARG_REQUEST_ID} and {@link #ARG_TOKEN}. The server is the one of the waiting
	 * request, never one the browser names. Answered with {@link ChatStatusReply#getStatus()}:
	 * {@link #STATUS_OK}, {@link #STATUS_REJECTED} (the server refused the token),
	 * {@link #STATUS_ERROR} (no answer from the server) or {@link #STATUS_IGNORED} (no such waiting
	 * request of the account). The sign-in is cancelled through {@link #CMD_RESPOND}.
	 * </p>
	 *
	 * <p>
	 * A technical command, so the token never reaches a recorded script. Only the browser of the
	 * person may send it, so that nobody but the person chooses the account to sign in with.
	 * </p>
	 *
	 * @see AccountRuns#signIn(Person, String, String)
	 */
	public static final String CMD_SIGN_IN = "signIn";

	/**
	 * Command that starts the sign-in of the account at the page of an MCP server's service
	 * (OAuth), for a sign-in a run of the account waits for.
	 *
	 * <p>
	 * Takes {@link #ARG_REQUEST_ID}. Answered with a {@link SignInStartReply}: {@link #STATUS_OK}
	 * with the address of the page of the service, which the browser opens in a window of its own;
	 * {@link #STATUS_ERROR} with the reason; {@link #STATUS_IGNORED} as for {@link #CMD_SIGN_IN}.
	 * The sign-in is cancelled through {@link #CMD_RESPOND}.
	 * </p>
	 *
	 * <p>
	 * Technical and browser only like {@link #CMD_SIGN_IN}: the address holds the state of the
	 * login, which no script and no agent gets.
	 * </p>
	 *
	 * @see AccountRuns#startSignIn(Person, String)
	 */
	public static final String CMD_START_SIGN_IN = "startSignIn";

	/**
	 * Command that answers a question of an MCP server, for which a run of the account waits
	 * (elicitation).
	 *
	 * <p>
	 * Takes {@link #ARG_REQUEST_ID}, {@link #ARG_RESPONSE} ({@link ElicitationRequest#ACCEPTED},
	 * {@link ElicitationRequest#DECLINED} or {@link AccountRuns#ELICITATION_CANCELLED}) and
	 * {@link #ARG_VALUES}. Answered with an {@link ElicitationReply}: {@link #STATUS_OK},
	 * {@link #STATUS_REJECTED} with the problems of the values, which leaves the question open, or
	 * {@link #STATUS_IGNORED} (no such waiting question of the account).
	 * </p>
	 *
	 * <p>
	 * Technical and browser only like {@link #CMD_SIGN_IN}: only the person answers, never an agent,
	 * and what the person enters never reaches a recorded script.
	 * </p>
	 *
	 * @see AccountRuns#answerElicitation(Person, String, String, Map)
	 */
	public static final String CMD_ANSWER_ELICITATION = "answerElicitation";

	/**
	 * Command that stops the run of a chat of the account, whichever of its windows started it
	 * (#465).
	 *
	 * <p>
	 * Takes {@link #ARG_SESSION_ID}; without one, stops what this conversation runs. Answered with
	 * a {@link CancelReply}.
	 * </p>
	 *
	 * @see AccountRuns#cancel(ConversationRuntime, Person, String)
	 */
	public static final String CMD_CANCEL = "cancel";

	/**
	 * Command that turns "auto-approve" on or off: for the chat {@link #ARG_SESSION_ID} names, and as
	 * the person's last choice, which a new chat starts with (#658, #948).
	 *
	 * <p>
	 * Takes {@link #ARG_MODE}, an {@link ApprovalMode} name. A command without a chat comes from a
	 * conversation that has no chat yet: it only stores the person's choice, and the send that
	 * creates the chat names the mode ({@link #ARG_APPROVAL_MODE}). A run of the chat that is
	 * working takes the new mode with its next approval, whichever window started it (#943).
	 * Answered with {@link ChatStatusReply#getStatus()}: {@link #STATUS_OK}, {@link
	 * #STATUS_NOT_FOUND} for a chat of another account, {@link #STATUS_ERROR} for a mode there is
	 * none of.
	 * </p>
	 */
	public static final String CMD_SET_APPROVAL_MODE = "setApprovalMode";

	/**
	 * Command that records what the user thought of one answer of a chat, on the recorded turn.
	 *
	 * <p>
	 * Takes {@link #ARG_SESSION_ID}, {@link #ARG_TURN_INDEX}, {@link #ARG_RATING} and {@link
	 * #ARG_NOTE}; the chat the conversation shows stays shown. Answered with {@link
	 * ChatStatusReply#getStatus()}: {@link #STATUS_OK}, or {@link #STATUS_NOT_FOUND} for a chat of
	 * another account.
	 * </p>
	 */
	public static final String CMD_RATE = "rate";

	/**
	 * Command that starts improving the draft in the composer, with the prompt improver configured
	 * for the conversation.
	 *
	 * <p>
	 * Takes {@link #ARG_DRAFT} and {@link #ARG_REQUEST_ID}, and is answered at once - the
	 * improvement is a call to a model and runs on a chat worker, so the window's other commands
	 * are not held up behind it. Its result arrives as transient state of the control the command
	 * was sent to ({@link #STATE_PROMPT_IMPROVED}), naming the request id; a control no longer
	 * displayed by then has nobody waiting for it. Answered with {@link
	 * ChatStatusReply#getStatus()}: {@link #STATUS_STARTED}; {@link #STATUS_ERROR} for a request or
	 * configuration that cannot be run; {@link #STATUS_REJECTED} with {@link
	 * ChatStatusReply#getReason()} when there is no room for the run.
	 * </p>
	 */
	public static final String CMD_IMPROVE_PROMPT = "improvePrompt";

	/**
	 * Command that cancels the improvement {@link #ARG_REQUEST_ID} names; its frame says {@code
	 * cancelled}. Answered with a {@link CancelReply}.
	 */
	public static final String CMD_CANCEL_PROMPT_IMPROVEMENT = "cancelPromptImprovement";

	/**
	 * Command that writes to one background subagent of a chat of the account, from its card.
	 *
	 * <p>
	 * Takes {@link #ARG_SUBAGENT_ID}, {@link #ARG_SESSION_ID}, {@link #ARG_PARENT_TOOL_CALL_ID} and
	 * {@link #ARG_TEXT}. Answered with a {@link SubagentMessageReply}: one of the {@link
	 * AccountRuns.SubagentMessageStatus} codes, and the id of a message that was sent.
	 * </p>
	 *
	 * @see AccountRuns#messageSubagent(ConversationRuntime, Person, String, String, String, String)
	 */
	public static final String CMD_MESSAGE_SUBAGENT = "messageSubagent";

	/**
	 * Command that stops one background subagent of a chat of the account; takes the arguments of
	 * {@link #CMD_MESSAGE_SUBAGENT} but the text, answered with a {@link CancelReply}.
	 */
	public static final String CMD_CANCEL_SUBAGENT = "cancelSubagent";

	/**
	 * Argument of {@link #CMD_RESPOND}, {@link #CMD_SIGN_IN}, {@link #CMD_START_SIGN_IN},
	 * {@link #CMD_ANSWER_ELICITATION} and the prompt improvement: the id of the request.
	 */
	public static final String ARG_REQUEST_ID = "requestId";

	/** Argument of {@link #CMD_RESPOND} and {@link #CMD_ANSWER_ELICITATION}: the decision or the answer. */
	public static final String ARG_RESPONSE = "response";

	/** Argument of {@link #CMD_RESPOND}: why a tool call was denied. */
	public static final String ARG_COMMENT = "comment";

	/** Argument of {@link #CMD_RESPOND}: what the user typed for a choice question. */
	public static final String ARG_OWN_WORDS = "ownWords";

	/** Argument of {@link #CMD_ANSWER_ELICITATION}: what the user entered, by the names of the fields. */
	public static final String ARG_VALUES = "values";

	/** Argument of {@link #CMD_SIGN_IN}: the token the user entered. */
	public static final String ARG_TOKEN = "token";

	/** Argument of {@link #CMD_SET_APPROVAL_MODE}: an {@link ApprovalMode} name. */
	public static final String ARG_MODE = "mode";

	/** Argument of {@link #CMD_RATE}: the zero-based index of the turn whose answer is rated. */
	public static final String ARG_TURN_INDEX = "turnIndex";

	/** Argument of {@link #CMD_RATE}: {@code up}, {@code down}, or empty to withdraw a rating. */
	public static final String ARG_RATING = "rating";

	/** Argument of {@link #CMD_RATE}: free text the user added. */
	public static final String ARG_NOTE = "note";

	/** Argument of {@link #CMD_IMPROVE_PROMPT}: the draft to improve. */
	public static final String ARG_DRAFT = "draft";

	/** Argument of {@link #CMD_MESSAGE_SUBAGENT} and {@link #CMD_CANCEL_SUBAGENT}: the subagent's id. */
	public static final String ARG_SUBAGENT_ID = "subagentId";

	/**
	 * Argument of {@link #CMD_MESSAGE_SUBAGENT} and {@link #CMD_CANCEL_SUBAGENT}: the lead's tool call
	 * that started the subagent, which tells it from a namesake.
	 */
	public static final String ARG_PARENT_TOOL_CALL_ID = "parentToolCallId";



	/** {@link ChatStatusReply#getStatus()}: done. */
	public static final String STATUS_OK = "ok";

	/**
	 * {@link ChatStatusReply#getStatus()} of {@link #CMD_RESPOND}: no run of the account waits for
	 * the request.
	 */
	public static final String STATUS_IGNORED = "ignored";

	/** {@link ChatStatusReply#getStatus()} of {@link #CMD_IMPROVE_PROMPT}: the improvement runs. */
	public static final String STATUS_STARTED = "started";

	/**
	 * Why an answer to a question of an MCP server that does not come from the browser of the person
	 * is refused, see {@link #refuseUnlessFromBrowser(ExecutableState)}.
	 */
	private static final ExecutableState ANSWER_ONLY_IN_BROWSER =
		ExecutableState.createDisabledState(I18NConstants.ERROR_ANSWER_ONLY_IN_BROWSER);

	/**
	 * Why a sign-in command that does not come from the browser of the person is refused, see
	 * {@link #refuseUnlessFromBrowser(ExecutableState)}.
	 */
	private static final ExecutableState SIGN_IN_ONLY_IN_BROWSER =
		ExecutableState.createDisabledState(I18NConstants.ERROR_SIGN_IN_ONLY_IN_BROWSER);

	private static final String CONTENT_TYPE_JSON = "application/json; charset=UTF-8";

	/** The name of an uploaded file the browser named none for. */
	private static final String UPLOAD_FILE_NAME = "upload.bin";

	/** The name a message goes under when the account has none. */
	private static final String ANONYMOUS_NAME = "Anonymous";

	/** The {@code input} channel holding the conversation shown, <code>null</code> for none. */
	private final ViewChannel _input;

	/** What this control offers the agent runs of its window and its own sends. */
	private final ChatWindowOffers _offers;

	/** The prompt improvements this control started. */
	private final PromptImprovements _improvements = new PromptImprovements(null);

	/** Orders the deliveries of batches and the numbers they get. */
	private final Object _deliveryLock = new Object();

	/**
	 * The number of the last batch of frames delivered, written under {@link #_deliveryLock}.
	 *
	 * <p>
	 * One count for the life of the control, across every conversation it shows: a browser tells a
	 * batch it holds already from the next one by it.
	 * </p>
	 */
	private volatile long _seq;

	/**
	 * The runtime of the conversation shown, <code>null</code> for none; written on the thread of
	 * the window.
	 */
	private volatile ConversationRuntime _runtime;

	/** The observation of the conversation while the control is displayed, <code>null</code> otherwise. */
	private ConversationFrames _frames;

	/**
	 * Whether the control is displayed: it then observes whatever conversation it shows, also one
	 * that is chosen after none was.
	 */
	private boolean _displayed;

	/** The sub-session of the browser window the control is in. */
	private final TLSubSessionContext _window;

	/** The snapshot written last, for a full state written where a new one cannot be read. */
	private volatile ConversationSnapshot _lastSnapshot;

	/**
	 * Creates a {@link ChatControl}.
	 *
	 * @param context
	 *        The view context of the element.
	 * @param reactModule
	 *        The client component rendering the element.
	 * @param input
	 *        The channel holding the conversation the element shows, <code>null</code> for an
	 *        element that shows none.
	 */
	protected ChatControl(ReactContext context, String reactModule, ViewChannel input) {
		super(context, null, reactModule);
		_input = input;
		_offers = new ChatWindowOffers(currentPerson());
		writeRenderState(this::putState);

		_runtime = runtimeOf(shownSession());
		enter(_runtime);
		putState(STATE_CONVERSATION, new ConversationState());
		addAttachListener(() -> {
			_displayed = true;
			observe();
		});
		// A control attached again (a remount after a view switch) tells the browser the conversation
		// as it is now: what the browser kept of it may be older.
		addAttachListener(() -> putState(STATE_CONVERSATION, new ConversationState()));
		addDetachListener(() -> {
			_displayed = false;
			unobserve();
		});
		addCleanupAction(this::unobserve);
		addCleanupAction(this::leaveShown);
		addCleanupAction(_improvements::cancel);

		_window = TLContextManager.getSubSession();
		TLSubSessionContext window = _window;
		addAttachListener(() -> ChatWindowOffers.register(window, _offers));
		addDetachListener(() -> ChatWindowOffers.unregister(window, _offers));
		addCleanupAction(() -> ChatWindowOffers.unregister(window, _offers));

		if (input != null) {
			ViewChannel.ChannelListener listener = (sender, oldValue, newValue) -> conversationChanged();
			input.addListener(listener);
			addCleanupAction(() -> input.removeListener(listener));
		}

		// The browser refuses a larger file before it is transmitted.
		putState(UploadSupport.MAX_UPLOAD_SIZE, Long.valueOf(maxUploadSize()));
	}

	/**
	 * The conversation the control shows: the session on its {@code input} channel if the acting
	 * account may read it, a {@link TLObject#tTransient() transient} one for a new conversation,
	 * <code>null</code> for none.
	 */
	protected final TLObject shownSession() {
		TLObject session = _input == null ? null : ChatSessionIds.sessionOf(_input.get());
		if (session == null || session.tTransient()) {
			return session;
		}
		return ChatHistoryService.isAllowed(currentPerson(), session, SimpleBoundCommandGroup.READ) ? session : null;
	}

	/** The runtime of the conversation the control shows, <code>null</code> for none. */
	protected final ConversationRuntime shownRuntime() {
		return _runtime;
	}

	/** The {@code input} channel, <code>null</code> for an element that shows no conversation. */
	protected final ViewChannel input() {
		return _input;
	}

	private static ConversationRuntime runtimeOf(TLObject session) {
		return session == null ? null : ConversationRuntimes.of(session);
	}

	/**
	 * Follows the {@code input} channel: observes the conversation it holds now and tells the browser
	 * with a full state.
	 */
	private void conversationChanged() {
		TLObject session = shownSession();
		ConversationRuntime next = runtimeOf(session);
		if (next != _runtime) {
			ConversationRuntime left = _runtime;
			unobserve();
			_runtime = next;
			persistSettings(left);
			enter(next);
			if (_displayed) {
				observe();
			}
		}
		putState(STATE_CONVERSATION, new ConversationState());
		conversationShown(session);
	}

	/**
	 * Called whenever the {@code input} channel was written, with what the control shows now.
	 *
	 * @param session
	 *        See {@link #shownSession()}.
	 */
	protected void conversationShown(TLObject session) {
		// Nothing by default.
	}

	/**
	 * Begins to show the conversation of the given runtime: a subagent that finishes or asks before
	 * anybody sends wakes the lead, and a result that ended before is no news any more.
	 */
	private void enter(ConversationRuntime runtime) {
		String sessionId = runtime == null ? null : runtime.sessionId();
		if (sessionId == null) {
			return;
		}
		Person person = currentPerson();
		TLObject session = ChatHistoryService.findAccessibleSession(sessionId, person, SimpleBoundCommandGroup.READ);
		if (session == null) {
			return;
		}
		boolean writable = ChatHistoryService.isAllowed(person, session, SimpleBoundCommandGroup.WRITE);
		runtime.chatState(person);
		runtime.existingSubagentRegistry(writable ? person : null);
		// A reader who may not write the chat leaves it as it is.
		if (writable) {
			ChatHistoryService.markSeen(session);
		}
	}

	/** Stores the settings of the conversation shown when the control goes. */
	private void leaveShown() {
		persistSettings(_runtime);
	}

	/** Stores the settings the account changed in the given conversation, if it may write it. */
	private void persistSettings(ConversationRuntime runtime) {
		String sessionId = runtime == null ? null : runtime.sessionId();
		Person person = currentPerson();
		if (sessionId == null || person == null) {
			return;
		}
		try {
			if (writeRefusal(sessionId, person) == null) {
				runtime.persistSettings(person);
			}
		} catch (RuntimeException ex) {
			Logger.warn("Could not store the settings of chat " + sessionId + ".", ex, ChatControl.class);
		}
	}

	/**
	 * Shows the given conversation: writes it onto the {@code input} channel, so that every element
	 * of the page that shows the channel follows.
	 */
	protected final void show(TLObject session) {
		if (_input != null) {
			_input.set(session);
		}
	}

	/**
	 * Starts observing the conversation shown: the control is displayed.
	 */
	private void observe() {
		ConversationRuntime runtime = _runtime;
		if (runtime == null) {
			return;
		}
		ConversationFrames frames;
		synchronized (_deliveryLock) {
			if (_frames != null) {
				return;
			}
			frames = new ConversationFrames(runtime, currentPerson(), Resources.getCurrentLocale(),
				observedFrames(), this::deliver);
			_frames = frames;
		}
		frames.setAccessLostListener(() -> accessLost(frames));
		configure(frames);
		if (!frames.start()) {
			synchronized (_deliveryLock) {
				if (_frames == frames) {
					_frames = null;
				}
			}
		} else {
			observed(frames);
		}
	}

	/**
	 * Takes the conversation off the window whose account may not read it any more. The input channel
	 * keeps the session; the control shows none, as for any other session the account may not read.
	 *
	 * <p>
	 * Called on the thread of the frames, which must not wait for the window: a request of the window
	 * may be waiting for the frames.
	 * </p>
	 *
	 * @param lost
	 *        The observation that ended. Nothing happens if the control shows something else by now.
	 */
	private void accessLost(ConversationFrames lost) {
		ChatThreads threads = ChatThreads.getInstance();
		if (threads == null) {
			return;
		}
		threads.endings().execute(() -> {
			try {
				WindowAccess access = ChatWindowService.inWindow(_window, () -> {
					if (frames() == lost) {
						conversationChanged();
					}
				});
				if (access != WindowAccess.DONE) {
					Logger.info("The transcript of a chat its account may not read any more stays in a window until "
						+ "it is rendered again: " + access, ChatControl.class);
				}
			} catch (RuntimeException ex) {
				Logger.error("Could not take a chat off the window of an account that may not read it any more.", ex,
					ChatControl.class);
			}
		});
	}

	/**
	 * Sets what the given encoder tells of this control before it starts observing.
	 */
	protected void configure(ConversationFrames frames) {
		// Nothing by default.
	}

	/**
	 * Called once the given encoder observes the conversation.
	 */
	protected void observed(ConversationFrames frames) {
		// Nothing by default.
	}

	/**
	 * Stops observing the conversation: the control is no longer displayed.
	 */
	private void unobserve() {
		ConversationFrames frames;
		synchronized (_deliveryLock) {
			frames = _frames;
			_frames = null;
		}
		if (frames != null) {
			frames.stop();
		}
	}

	/** The observation of the conversation shown, <code>null</code> while the control is not displayed. */
	protected final ConversationFrames frames() {
		synchronized (_deliveryLock) {
			return _frames;
		}
	}

	/**
	 * Delivers a batch of frames to the browser, numbered after the one before.
	 *
	 * <p>
	 * Called on the thread of {@link ConversationFrames}. The number counts only once the batch is
	 * on its way, so a snapshot taken meanwhile never claims a batch the browser does not get.
	 * </p>
	 */
	boolean deliver(List<String> frames) {
		synchronized (_deliveryLock) {
			long next = _seq + 1;
			if (!sendTransientStateAsync(STATE_FRAMES, new ConversationFrames.Batch(next, frames))) {
				return false;
			}
			_seq = next;
			return true;
		}
	}

	/**
	 * The names of the frames this control shows, <code>null</code> for all.
	 *
	 * <p>
	 * A control that shows only part of a run - whether it works - names what it reads; the
	 * others are not delivered to it.
	 * </p>
	 */
	protected Set<String> observedFrames() {
		return null;
	}

	/**
	 * Whether the browser element of this control shows the transcript of the conversation, which
	 * its {@link #STATE_CONVERSATION} then carries.
	 */
	protected boolean showsTranscript() {
		return true;
	}

	/**
	 * The conversation the control shows, as it stands now, with the number of the last batch of
	 * frames delivered before.
	 *
	 * <p>
	 * The number is read first: what the snapshot shows is at least what the batches up to it told,
	 * and the batches after it may repeat a little of it, which the browser recognizes (turn ids,
	 * the position of the streamed text). A snapshot that cannot be read - the full state is written
	 * on a thread that cannot reach the conversation - is the one written last, which the browser
	 * holds already.
	 * </p>
	 */
	final ConversationSnapshot snapshot() {
		long seq = _seq;
		ConversationSnapshot last = _lastSnapshot;
		try {
			Person person = currentPerson();
			ConversationRuntime runtime = readable(_runtime, person);
			ConversationSnapshot result = ConversationSnapshot.create().setSeq(seq);
			if (runtime != null) {
				String sessionId = runtime.sessionId();
				result.setKey(runtime.key())
					.setSessionId(sessionId == null ? "" : sessionId)
					.setRunState(RunStateFrame.of(runtime, person));
				if (person != null) {
					DraftEvent draft = runtime.draftEvent(person);
					result.setDraft(draft.getText()).setDraftAttachments(draft.getAttachments());
				}
				if (sessionId != null && showsTranscript()) {
					result.setTranscript(ChatTranscripts.sessionDetail(runtime, person, sessionId));
				}
			}
			_lastSnapshot = result;
			return result;
		} catch (IOException | RuntimeException ex) {
			Logger.error("Failed to read the conversation of a chat control.", ex, ChatControl.class);
			return last == null ? ConversationSnapshot.create().setSeq(seq) : last;
		}
	}

	/** The given conversation, <code>null</code> when it is stored and the account may not read it (any more). */
	private static ConversationRuntime readable(ConversationRuntime runtime, Person person) {
		String sessionId = runtime == null ? null : runtime.sessionId();
		return sessionId == null
			|| ChatHistoryService.findAccessibleSession(sessionId, person, SimpleBoundCommandGroup.READ) != null
				? runtime : null;
	}

	/**
	 * The value of {@link #STATE_CONVERSATION}: a {@link #snapshot()} taken whenever the state is
	 * written - the rendered output, the full state after a reconnect or a missed event.
	 */
	private final class ConversationState implements DataObject {

		@Override
		public void writeTo(JsonWriter out) throws IOException {
			snapshot().writeTo(out);
		}

		@Override
		public void writeContent(JsonWriter out) throws IOException {
			snapshot().writeContent(out);
		}

		@Override
		public void readContent(JsonReader in) {
			throw new UnsupportedOperationException("A snapshot is written only.");
		}
	}

	/** What this control offers the agent runs of its window and its own sends. */
	protected final ChatWindowOffers offers() {
		return _offers;
	}

	/** The prompt improvements this control starts. */
	protected final PromptImprovements improvements() {
		return _improvements;
	}

	/**
	 * Re-reads who is signed in, the session's language and the user's auto-approve choice.
	 *
	 * <p>
	 * A browser reload re-renders the control tree the window already holds, so this hook is the
	 * only place that runs again. Writing them in the constructor alone would replay the first
	 * render's values for the life of the window (Gitea #423).
	 * </p>
	 */
	@Override
	protected void onBeforeWrite() {
		super.onBeforeWrite();
		// Only what changed: a state that is changed by writing it is never up to date.
		writeRenderState(this::putStateIfChanged);
	}

	/**
	 * Writes what every chat element needs and has to be read again on every render into the
	 * control's state: whether somebody is signed in and who, the session's language, the offsets of
	 * the account's time zone ({@link UtcOffsets#UTC_OFFSETS}) and the user's auto-approve choice.
	 *
	 * <p>
	 * Every chat control calls this from its constructor and from its {@code onBeforeWrite} hook,
	 * because that is the one moment that happens again when the browser is reloaded. The engine
	 * re-renders the control tree the window already holds, deliberately, so that a table keeps its
	 * selection - which means a value captured at construction time is the value of the first
	 * render forever (Gitea #423). The language follows a switch in the account menu from the next
	 * render on, without a new login (Gitea #662).
	 * </p>
	 */
	public static void writeRenderState(BiConsumer<String, Object> put) {
		Person person = TLContext.isAnonymous() ? null : currentPerson();
		// The browser shows a sign-in note instead of a composer while nobody is signed in.
		put.accept(STATE_AUTHENTICATED, Boolean.valueOf(person != null));
		put.accept(STATE_USER_NAME, person == null || person.getName() == null ? DEFAULT_USER_NAME : person.getName());
		String welcome = person == null ? null : WelcomeName.of(person);
		put.accept(STATE_WELCOME_NAME, welcome == null ? "" : welcome);
		// The session's language now, not the one of the first render (Gitea #662).
		put.accept(STATE_LANGUAGE, currentLanguage());
		// The time zone of the account: the browser writes the times of messages of any age in it.
		put.accept(UtcOffsets.UTC_OFFSETS, UtcOffsets.since(ThreadContext.getTimeZone(), EARLIEST_TIME));
		// The person's last position of the auto-approve switch, which a new chat starts with.
		put.accept(STATE_APPROVAL_MODE, ApprovalChoice.load().name());
	}

	/** The offsets only let the browser write times in the time zone of the account. */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), UtcOffsets.UTC_OFFSETS);
	}

	private static String currentLanguage() {
		TLContext tlContext = TLContext.getContext();
		Locale locale = tlContext == null ? null : tlContext.getCurrentLocale();
		return locale == null ? Locale.ENGLISH.getLanguage() : locale.getLanguage();
	}

	/**
	 * Resolves a configured text in the acting account's language.
	 *
	 * <p>
	 * The browser gets words, not keys: every element of this module resolves its configured texts
	 * here, on the server, in the session's own locale. An unset option is the empty string rather
	 * than {@code null}, because the browser reads such a state entry as "nothing configured" and
	 * falls back to its own bundle.
	 * </p>
	 */
	public static String resolveText(ResKey key) {
		if (key == null) {
			return "";
		}
		return Resources.getInstance().getString(key);
	}

	/**
	 * The one model object a channel value names: the object itself, or the single row of a
	 * selection; <code>null</code> for nothing, several objects or anything that is no object.
	 *
	 * <p>
	 * As a subject: an empty channel means the page was showing nothing, and several objects on it
	 * name no single thing the conversation could be about; neither stamps a subject. A conversation
	 * with no subject is simply in no scoped list.
	 * </p>
	 *
	 * @param channelValue
	 *        What stands on a channel: one object, a one-row selection, several, or nothing.
	 */
	public static TLObject singleObject(Object channelValue) {
		if (channelValue instanceof TLObject object) {
			return object;
		}
		if (channelValue instanceof Collection<?> many && many.size() == 1) {
			Object single = many.iterator().next();
			return single instanceof TLObject object ? object : null;
		}
		return null;
	}

	/**
	 * Stores the text the user has not sent yet, see {@link #CMD_SET_DRAFT}.
	 */
	@ReactCommandHandler(value = CMD_SET_DRAFT, technical = true, params = {
		@ReactParam(name = ARG_TEXT, type = "string", description = "The unsent text."),
		@ReactParam(name = ARG_KEY, type = "string",
			description = "The key of the conversation the text belongs to.")
	})
	public void setDraft(Map<String, Object> args) {
		Person person = actingPerson();
		ConversationRuntime runtime = _runtime;
		if (person == null || runtime == null) {
			return;
		}
		String key = stringArg(args, ARG_KEY);
		if (key != null && !key.isEmpty() && !key.equals(runtime.key())) {
			return;
		}
		String text = stringArg(args, ARG_TEXT);
		runtime.setDraft(person, text == null ? "" : text, frames());
	}

	/**
	 * Deletes a chat the account may write, see {@link #CMD_DELETE_SESSION}.
	 */
	@ReactCommandHandler(value = CMD_DELETE_SESSION, params = {
		@ReactParam(name = ARG_SESSION_ID, type = "string", description = "The id of the chat to delete.")
	})
	public SessionDeleteReply deleteSession(Map<String, Object> args) {
		String sessionId = stringArg(args, ARG_SESSION_ID);
		Person person = currentPerson();
		TLObject session = writeRefusal(sessionId, person) == null
			? ChatSessionIds.accessibleSession(sessionId, person, SimpleBoundCommandGroup.WRITE)
			: null;
		if (session != null) {
			boolean shown = session.equals(shownSession());
			ChatHistoryService.deleteSession(session);
			if (shown) {
				// The place goes on with a new conversation, as after "new chat".
				show(ChatHistoryService.newDraft(person, null));
			}
		}
		return SessionDeleteReply.create().setDeleted(session != null);
	}

	/**
	 * Sends a message, see {@link #CMD_SEND}.
	 */
	@ReactCommandHandler(value = CMD_SEND, params = {
		@ReactParam(name = ARG_TEXT, type = "string", description = "The message."),
		@ReactParam(name = ARG_SESSION_ID, type = "string",
			description = "The chat to send into; empty creates a chat."),
		@ReactParam(name = ARG_AGENT, type = "string", description = "The agent of the turn."),
		@ReactParam(name = ARG_MODEL, type = "string", description = "The model of the turn."),
		@ReactParam(name = ARG_MCP_OVERRIDE, type = "boolean",
			description = "Whether the named MCP servers replace the agent's own."),
		@ReactParam(name = ARG_MCP_SERVERS, type = "array", description = "The MCP servers of the turn."),
		@ReactParam(name = ARG_EFFORT, type = "string", description = "How hard the model may think."),
		@ReactParam(name = ARG_APPROVAL_MODE, type = "string",
			description = "The position of the auto-approve switch at the send.")
	})
	public ChatSendReply send(Map<String, Object> args) {
		return sendTurn(args, null);
	}

	/**
	 * Drops a turn and sends the edited message in its place, see {@link #CMD_EDIT_SEND}.
	 */
	@ReactCommandHandler(value = CMD_EDIT_SEND, params = {
		@ReactParam(name = ARG_SESSION_ID, type = "string", description = "The chat whose turn is edited."),
		@ReactParam(name = ARG_FROM_TURN, type = "number", description = "The first turn to drop."),
		@ReactParam(name = ARG_TEXT, type = "string", description = "The edited message."),
		@ReactParam(name = ARG_KEEP_FILES, type = "array",
			description = "The identifiers of the files of the message that stay; all of them when missing."),
		@ReactParam(name = ARG_AGENT, type = "string", description = "The agent of the turn."),
		@ReactParam(name = ARG_MODEL, type = "string", description = "The model of the turn."),
		@ReactParam(name = ARG_MCP_OVERRIDE, type = "boolean",
			description = "Whether the named MCP servers replace the agent's own."),
		@ReactParam(name = ARG_MCP_SERVERS, type = "array", description = "The MCP servers of the turn."),
		@ReactParam(name = ARG_EFFORT, type = "string", description = "How hard the model may think."),
		@ReactParam(name = ARG_APPROVAL_MODE, type = "string",
			description = "The position of the auto-approve switch at the send.")
	})
	public ChatSendReply editSend(Map<String, Object> args) {
		Person person = actingPerson();
		if (person == null) {
			return status(STATUS_FORBIDDEN);
		}
		String sessionId = blankToNull(stringArg(args, ARG_SESSION_ID));
		Number fromTurn = args == null ? null : (args.get(ARG_FROM_TURN) instanceof Number n ? n : null);
		if (sessionId == null || fromTurn == null) {
			return status(STATUS_ERROR);
		}
		String refused = writeRefusal(sessionId, person);
		if (refused != null) {
			return status(refused);
		}
		TLObject session = ChatSessionIds.accessibleSession(sessionId, person, SimpleBoundCommandGroup.WRITE);
		// Busy means a run of that chat is writing into the turns that would go; a run of another
		// chat does not touch them.
		if (ConversationRuntimes.of(sessionId).isBusy()) {
			return status(STATUS_BUSY);
		}
		ConversationBackend backend = ChatTranscripts.backendOf(session);
		SendRefusal refusal = backend == null ? null
			: SendRefusal.unsupported(backend.features().editMessages(),
				com.top_logic.ai.chat.backend.I18NConstants.EDIT_NOT_SUPPORTED);
		if (refusal != null) {
			return refused(refusal);
		}
		Turn edited = turnAt(ConversationRuntimes.of(sessionId).chatState(person), fromTurn.intValue());
		List<Part.FilePart> files = keptFiles(args, edited);
		if (files == null) {
			return status(STATUS_FORBIDDEN);
		}
		return sendTurn(args, new ChatProcessor.Replacement(edited, files, true));
	}

	/** The turn with the given index, <code>null</code> when the chat has none. */
	private static Turn turnAt(ChatState chat, int index) {
		List<Turn> turns = chat.log().turns();
		return index < 0 || index >= turns.size() ? null : turns.get(index);
	}

	/**
	 * The files of the given message that {@link #ARG_KEEP_FILES} names, in their order; all of them when
	 * the argument is missing.
	 *
	 * @return <code>null</code> when the argument names anything but files of the message.
	 */
	private static List<Part.FilePart> keptFiles(Map<String, Object> args, Turn message) {
		List<Part.FilePart> files = message == null ? List.of() : userFilesOf(message);
		Object value = args.get(ARG_KEEP_FILES);
		if (value == null) {
			return files;
		}
		if (!(value instanceof Collection<?> named)) {
			return null;
		}
		Set<String> known = files.stream().map(Part.FilePart::fileId).collect(Collectors.toSet());
		if (!known.containsAll(named)) {
			return null;
		}
		return files.stream().filter(file -> named.contains(file.fileId())).toList();
	}

	/**
	 * Sends a message, in the place of an earlier one if there is a replacement.
	 *
	 * @param replacement
	 *        What the message replaces, <code>null</code> for a plain send. An edited message carries
	 *        the files it keeps: the files attached to the message being written stay for that one.
	 */
	private ChatSendReply sendTurn(Map<String, Object> args, ChatProcessor.Replacement replacement) {
		Person person = actingPerson();
		if (person == null) {
			return status(STATUS_FORBIDDEN);
		}
		boolean edit = replacement != null;
		// The conversation the send goes to: the named chat, else the new conversation the control
		// shows, whose files and text the chat the send creates takes over.
		ConversationRuntime target = runtimeFor(blankToNull(stringArg(args, ARG_SESSION_ID)));
		if (target == null) {
			return status(STATUS_FORBIDDEN);
		}
		ChatAttachments draft = target.attachments(person);
		List<ChatAttachments.Entry> attached = edit ? List.of() : draft.entries();
		String text = stringArg(args, ARG_TEXT);
		String message = text == null ? "" : text.trim();
		if (message.isEmpty() && attached.isEmpty() && (!edit || replacement.files().isEmpty())) {
			return status(STATUS_ERROR);
		}
		ApprovalMode shown;
		try {
			String mode = blankToNull(stringArg(args, ARG_APPROVAL_MODE));
			shown = mode == null ? null : ApprovalMode.valueOf(mode);
		} catch (IllegalArgumentException ex) {
			return status(STATUS_ERROR);
		}

		String sessionId = blankToNull(stringArg(args, ARG_SESSION_ID));
		// One reading of the account's spend for the pre-checks, the send and the run (#835).
		RunLimits.SpendReading spendReading = RunLimits.spendReading(person);
		TLObject newConversation = draft();
		TLObject created = null;
		String title = null;
		// Whether the send created the subject of the chat it created: such a chat is kept also when
		// the send fails, so that no subject is left without its conversation.
		boolean keep = false;
		if (sessionId == null) {
			TLObject subject = newSubject();
			ChatSubjectFactory factory = subject == null ? _offers.subjectFactory() : null;
			// What refuses the first message without the chat is asked before the chat exists, so that
			// a refused first message leaves nothing behind. A subject the factory would create does not
			// exist yet: whether the conversation may be begun is asked without one.
			if (newConversationRefusal() != null) {
				return status(STATUS_FORBIDDEN)
					.setReason(Resources.getInstance().getString(I18NConstants.ERROR_NEW_CONVERSATION_NOT_WRITABLE));
			}
			BackendFeatures features = newChatFeatures(subject, factory);
			ChatSendReply refusal = firstSendRefusal(person, features,
				runOptions(args, blankToNull(stringArg(args, ARG_EFFORT))), attached, spendReading);
			if (refusal != null) {
				return refusal;
			}
			// Asked before anything is stored: the send shows the chat it creates, and its subject.
			Set<StateHandler> objections = new LinkedHashSet<>(_input == null ? List.of() : _input.dirtyHandlers());
			if (factory != null) {
				objections.addAll(factory.objections());
			}
			if (!objections.isEmpty()) {
				String written = target.draft(person);
				DirtyConfirmDialogControl.openDialog(getReactContext(),
					new ChannelVetoException(new ArrayList<>(objections),
						() -> sendAnswered(args, replacement, target, person, written)));
				return status(STATUS_ASKED);
			}
			if (factory != null) {
				try {
					subject = factory.create(message, ChatAttachments.contentOf(attached));
				} catch (TopLogicException ex) {
					return status(STATUS_FORBIDDEN).setReason(Resources.getInstance().getString(ex.getErrorKey()));
				}
			}
			// The first send is what stores a chat, titled after what was said if it has no title yet,
			// with the mode the user set on it before it was stored, about its own subject or else
			// about what the page shows now.
			title = newTitle(message);
			created = ChatHistoryService.createSession(title, person, shown == null ? ApprovalMode.MANUAL : shown, subject);
			if (created == null) {
				if (factory != null) {
					factory.discard(subject);
				}
				return status(STATUS_ERROR);
			}
			// The chat was written on the store's writer thread, at a revision newer than this
			// thread's view of the knowledge base.
			HistoryUtils.updateSessionRevision();
			sessionId = ChatSessionIds.idOf(created);
			boolean promoted = false;
			try {
				if (factory != null) {
					factory.show(subject);
				}
				// The stored chat takes over what the new conversation held - the unsent text and files
				// of every account, the settings -, and every place showing the channel follows it before
				// the run starts.
				ConversationRuntimes.promote(target, ConversationRuntimes.of(created), person);
				promoted = true;
				show(created);
			} catch (RuntimeException ex) {
				// Refused although nobody objected before: nothing is left of the chat.
				try {
					if (promoted) {
						ConversationRuntimes.promote(ConversationRuntimes.of(created), target, person);
					}
					if (factory != null) {
						factory.hide(subject);
					}
					ChatHistoryService.deleteSession(created);
					if (factory != null) {
						factory.discard(subject);
					}
				} catch (RuntimeException failure) {
					ex.addSuppressed(failure);
				}
				throw ex;
			}
			keep = factory != null;
		} else {
			// The id arrives from the browser, so without this it names whichever chat the caller
			// cares to type.
			String refused = writeRefusal(sessionId, person);
			if (refused != null) {
				return status(refused);
			}
		}
		ConversationRuntime runtime = target;
		if (created != null) {
			runtime = ConversationRuntimes.of(created);
		}
		boolean sent = false;
		try {
			ChatSendReply reply =
				sendInto(runtime, person, sessionId, message, attached, shown, args, replacement, spendReading);
			sent = STATUS_PROCESSING.equals(reply.getStatus());
			if (sent) {
				runtime.attachments(person).removeAll(attached);
				if (!edit) {
					// The controls of the conversation clear their text by the frame, this one by its
					// own composer: a text typed right after the send stays.
					runtime.setDraft(person, "", frames());
				}
				reply.setTitle(title);
			} else if (keep) {
				// The chat stays open with the message unsent: a send again goes into it, with the same
				// files.
				reply.setSessionId(sessionId);
			}
			return reply;
		} finally {
			if (created != null && !sent && !keep) {
				// A send that went nowhere has produced nothing to keep, and an empty chat in the
				// list is a row the user would have to tidy away. The new conversation gets back what
				// it held.
				ConversationRuntimes.promote(runtime, target, person);
				ChatHistoryService.deleteSession(created);
				show(newConversation);
			}
		}
	}

	/**
	 * Sends the message after the user has saved or discarded the unsaved changes the send asked
	 * about. The browser has its {@link #STATUS_ASKED reply} already: the composer is told that the
	 * message went, and the user why it did not.
	 *
	 * @param written
	 *        The unsent text of the conversation when the message was sent. A text written since stays.
	 */
	private void sendAnswered(Map<String, Object> args, ChatProcessor.Replacement replacement,
			ConversationRuntime target, Person person, String written) {
		boolean unchanged = written.equals(target.draft(person));
		ChatSendReply reply = sendTurn(args, replacement);
		switch (reply.getStatus()) {
			case STATUS_PROCESSING:
				if (unchanged && _runtime != null) {
					// Only a change is told; the composer of this control still shows the text.
					_runtime.setDraft(person, written, frames());
					_runtime.setDraft(person, "", null);
				}
				break;
			case STATUS_ASKED:
				break;
			default:
				String reason = reply.getReason();
				throw new TopLogicException(
					reason == null ? I18NConstants.ERROR_MESSAGE_NOT_SENT : ResKey.text(reason));
		}
	}

	/** What a conversation the given backend answers offers, <code>null</code> for the framework's own agent. */
	private static BackendFeatures featuresOf(ConversationBackend backend) {
		return backend == null ? null : backend.features();
	}

	/**
	 * What the backend offers that answers the conversation a send creates, <code>null</code> for the
	 * framework's own agent.
	 *
	 * @param subject
	 *        The object the conversation is created about, <code>null</code> for none.
	 * @param factory
	 *        What creates the subject with the first message when there is none, <code>null</code>
	 *        for nothing.
	 * @see ChatWindowOffers#subject()
	 * @see ChatWindowOffers#subjectFactory()
	 */
	private static BackendFeatures newChatFeatures(TLObject subject, ChatSubjectFactory factory) {
		if (subject != null || factory == null) {
			return featuresOf(ChatTranscripts.backendAbout(subject));
		}
		return ConversationBackendService.backendFeaturesFor(factory.type());
	}

	/**
	 * Why the first message of a conversation that does not exist yet is not sent, or
	 * <code>null</code> when nothing that is decidable without the conversation refuses it.
	 *
	 * @param features
	 *        What the backend that will answer the conversation offers, <code>null</code> for the
	 *        framework's own agent.
	 */
	private static ChatSendReply firstSendRefusal(Person person,
			BackendFeatures features, ChatProcessor.ChatRunOptions options, List<ChatAttachments.Entry> attached,
			RunLimits.SpendReading spendReading) {
		SendRefusal refusal = sendRefusal(features, person, options, ChatAttachments.filesOf(attached));
		if (refusal != null) {
			return refused(refusal);
		}
		String noRoom = ChatProcessor.noRoomReason(person, spendReading, features == null ? options : null);
		if (noRoom != null) {
			return status(STATUS_REJECTED).setReason(noRoom);
		}
		return null;
	}

	/**
	 * Why a message with the given files and turn settings is not sent into a conversation with the
	 * given features, or <code>null</code> when it may be sent.
	 *
	 * @param features
	 *        What the backend that answers the conversation offers, <code>null</code> for the
	 *        framework's own agent.
	 */
	private static SendRefusal sendRefusal(BackendFeatures features, Person person,
			ChatProcessor.ChatRunOptions options, List<AttachmentPolicy.MessageFile> files) {
		// A conversation a backend answers runs no agent of this application, so what the agent policy
		// says about the account's agents does not apply to it; what the backend supports does.
		if (features == null) {
			SendRefusal refusal = SendRefusal.forRun(person, options);
			if (refusal != null) {
				return refusal;
			}
		}
		// The files were checked against the same policy when they were attached; the answerer of the
		// conversation may have changed since.
		ResKey notCarried = ConversationBackendService.attachmentPolicy(features).check(files);
		return notCarried == null ? null : SendRefusal.forbidden(Resources.getInstance().getString(notCarried));
	}

	/**
	 * Sends a message into the given conversation.
	 *
	 * @param spendReading
	 *        The reading of the account's spend the send's checks share, see
	 *        {@link RunLimits#spendReading}.
	 */
	private ChatSendReply sendInto(ConversationRuntime runtime, Person person, String sessionId,
			String message, List<ChatAttachments.Entry> attached, ApprovalMode shown, Map<String, Object> args,
			ChatProcessor.Replacement replacement, RunLimits.SpendReading spendReading) {
		// The turn runs with the mode the switch shows at the send, whatever reached the server
		// before: a switch still on its way must not make the turn ask while the browser answers by
		// itself, or approve while the person sees the switch off.
		if (shown != null) {
			if (runtime.chatState(person).approvalMode() != shown) {
				ApprovalChoice.applyToChat(frames(), person, sessionId, shown);
			}
			ApprovalChoice.save(shown);
		}
		String effort = blankToNull(stringArg(args, ARG_EFFORT));
		ChatProcessor.ChatRunOptions options = runOptions(args, effort);
		ConversationBackend backend =
			ChatTranscripts.backendOf(ChatSessionIds.accessibleSession(sessionId, person, SimpleBoundCommandGroup.WRITE));
		SendRefusal refusal = sendRefusal(featuresOf(backend), person, options,
			replacement == null ? ChatAttachments.filesOf(attached) : filesOf(replacement));
		if (refusal != null) {
			return refused(refusal);
		}
		runtime.chatState(person).setEffort(effort);
		ChatProcessor.SendResult result = replacement == null
			? ChatProcessor.sendMessage(runtime, origin(person), userName(person), message,
				ChatAttachments.contentOf(attached), options, _offers.facts(), spendReading)
			: ChatProcessor.resendMessage(runtime, origin(person), userName(person), message, replacement, options,
				_offers.facts(), spendReading);
		ChatSendReply reply = sendResult(result);
		if (replacement != null) {
			reply.setRemovedTurns(Integer.valueOf(result.getRemovedTurns()));
		}
		if (result.getTaskId() != null) {
			reply.setSessionId(sessionId).setFeatures(ChatTranscripts.featuresDto(backend));
		}
		return reply;
	}

	/**
	 * Answers the last message again, see {@link #CMD_REGENERATE}.
	 *
	 * <p>
	 * The previous answer is not kept beside the new one: the user asked for that turn to be done
	 * differently, so the turn is removed - from the session's memory and from its recorded
	 * transcript - and the same user message is sent once more. What the browser then shows is the
	 * replacement, in the place the old answer occupied.
	 * </p>
	 */
	@ReactCommandHandler(value = CMD_REGENERATE, params = {
		@ReactParam(name = ARG_SESSION_ID, type = "string", description = "The chat whose last answer is redone."),
		@ReactParam(name = ARG_AGENT, type = "string", description = "The agent of the new run."),
		@ReactParam(name = ARG_MODEL, type = "string", description = "The model of the new run."),
		@ReactParam(name = ARG_MCP_OVERRIDE, type = "boolean",
			description = "Whether the named MCP servers replace the agent's own."),
		@ReactParam(name = ARG_MCP_SERVERS, type = "array", description = "The MCP servers of the new run."),
		@ReactParam(name = ARG_EFFORT, type = "string", description = "How hard the model may think.")
	})
	public ChatSendReply regenerate(Map<String, Object> args) {
		Person person = actingPerson();
		if (person == null) {
			return status(STATUS_FORBIDDEN);
		}
		String sessionId = blankToNull(stringArg(args, ARG_SESSION_ID));
		if (sessionId == null) {
			return status(STATUS_NOT_FOUND);
		}
		String refused = writeRefusal(sessionId, person);
		if (refused != null) {
			return status(refused);
		}
		TLObject session = ChatSessionIds.accessibleSession(sessionId, person, SimpleBoundCommandGroup.WRITE);
		ConversationRuntime runtime = ConversationRuntimes.of(sessionId);
		if (runtime.isBusy()) {
			return status(STATUS_BUSY);
		}
		String effort = blankToNull(stringArg(args, ARG_EFFORT));
		ChatProcessor.ChatRunOptions options = runOptions(args, effort);
		// Everything that refuses is asked before the turn is removed: a regenerate that is refused must
		// leave the answer it was going to replace where it is.
		ConversationBackend backend = ChatTranscripts.backendOf(session);
		SendRefusal unsupported = backend == null ? null
			: SendRefusal.unsupported(backend.features().regenerate(),
				com.top_logic.ai.chat.backend.I18NConstants.REGENERATE_NOT_SUPPORTED);
		if (unsupported != null) {
			return refused(unsupported);
		}
		ChatState chat = runtime.chatState(person);
		Turn last = turnAt(chat, chat.log().turnCount() - 1);
		String message = last == null ? "" : userTextOf(last);
		ChatProcessor.Replacement replacement = new ChatProcessor.Replacement(last,
			last == null ? List.of() : userFilesOf(last), last != null && last.edited());
		SendRefusal refusal = sendRefusal(featuresOf(backend), person, options, filesOf(replacement));
		if (refusal != null) {
			return refused(refusal);
		}
		if (message.isBlank() && replacement.files().isEmpty()) {
			// There is no message, or the last turn is none that a message of the user opened, e.g. one
			// for the news of subagents.
			return status(STATUS_ERROR);
		}
		// One reading of the account's spend for the pre-check here, the send's and the run's (#835).
		RunLimits.SpendReading spendReading = RunLimits.spendReading(person);
		String noRoom = ChatProcessor.noRoomReason(person, spendReading, backend == null ? options : null);
		if (noRoom != null) {
			return status(STATUS_REJECTED).setReason(noRoom);
		}
		chat.setEffort(effort);
		ChatProcessor.SendResult result = ChatProcessor.resendMessage(runtime, origin(person),
			userName(person), message, replacement, options, _offers.facts(), spendReading);
		return sendResult(result)
			.setRemovedTurns(Integer.valueOf(result.getRemovedTurns()))
			.setText(message);
	}

	/**
	 * Takes a file off the message being written, see {@link #CMD_REMOVE_ATTACHMENT}.
	 */
	@ReactCommandHandler(value = CMD_REMOVE_ATTACHMENT, params = {
		@ReactParam(name = ARG_ATTACHMENT_ID, type = "string", description = "The id of the file."),
		@ReactParam(name = ARG_SESSION_ID, type = "string",
			description = "The chat the file is attached in; empty for a chat not yet created.")
	})
	public void removeAttachment(Map<String, Object> args) {
		String id = stringArg(args, ARG_ATTACHMENT_ID);
		String sessionId = blankToNull(stringArg(args, ARG_SESSION_ID));
		Person person = actingPerson();
		if (id == null || person == null || changeRefusal(sessionId, person) != null) {
			return;
		}
		ConversationRuntime runtime = runtimeFor(sessionId);
		if (runtime != null) {
			runtime.attachments(person).remove(id);
		}
	}

	/**
	 * Answers what a run of the account asks, see {@link #CMD_RESPOND}.
	 */
	@ReactCommandHandler(value = CMD_RESPOND, params = {
		@ReactParam(name = ARG_REQUEST_ID, type = "string", required = true,
			description = "The id of the approval or question."),
		@ReactParam(name = ARG_RESPONSE, type = "string", required = true,
			description = "APPROVED, APPROVED_FOR_SESSION, REJECTED, or the answer to a question."),
		@ReactParam(name = ARG_COMMENT, type = "string", description = "Why a tool call was denied."),
		@ReactParam(name = ARG_OWN_WORDS, type = "string",
			description = "What the user typed for a choice question.")
	})
	public ChatStatusReply respond(Map<String, Object> args) {
		Person person = actingPerson();
		String requestId = stringArg(args, ARG_REQUEST_ID);
		String refused = writeRefusal(chatOfRequest(person, requestId), person);
		if (refused != null) {
			return statusReply(refused);
		}
		boolean answered = person != null && AccountRuns.respond(person, requestId,
			stringArg(args, ARG_RESPONSE), stringArg(args, ARG_COMMENT), stringArg(args, ARG_OWN_WORDS),
			AccountRuns.ANSWERED_IN_CHAT);
		return statusReply(answered ? STATUS_OK : STATUS_IGNORED);
	}

	/**
	 * Signs the account in at the MCP server of a waiting sign-in request, see {@link #CMD_SIGN_IN}.
	 */
	@ReactCommandHandler(value = CMD_SIGN_IN, technical = true, params = {
		@ReactParam(name = ARG_REQUEST_ID, type = "string", required = true,
			description = "The id of the sign-in request."),
		@ReactParam(name = ARG_TOKEN, type = "string", required = true,
			description = "The token the user entered.")
	})
	public ChatStatusReply signIn(Map<String, Object> args) {
		refuseUnlessFromBrowser(SIGN_IN_ONLY_IN_BROWSER);
		Person person = actingPerson();
		String requestId = stringArg(args, ARG_REQUEST_ID);
		String refused = writeRefusal(chatOfRequest(person, requestId), person);
		if (refused != null) {
			return statusReply(refused);
		}
		if (person == null) {
			return statusReply(STATUS_IGNORED);
		}
		switch (AccountRuns.signIn(person, requestId, stringArg(args, ARG_TOKEN))) {
			case SIGNED_IN:
				return statusReply(STATUS_OK);
			case REJECTED:
				return statusReply(STATUS_REJECTED);
			case FAILED:
				return statusReply(STATUS_ERROR);
			case IGNORED:
				return statusReply(STATUS_IGNORED);
		}
		throw new IllegalStateException("Unknown sign-in status.");
	}

	/**
	 * Starts the sign-in of the account at the page of the service of a waiting sign-in request,
	 * see {@link #CMD_START_SIGN_IN}.
	 */
	@ReactCommandHandler(value = CMD_START_SIGN_IN, technical = true, params = {
		@ReactParam(name = ARG_REQUEST_ID, type = "string", required = true,
			description = "The id of the sign-in request.")
	})
	public SignInStartReply startSignIn(Map<String, Object> args) {
		refuseUnlessFromBrowser(SIGN_IN_ONLY_IN_BROWSER);
		Person person = actingPerson();
		String requestId = stringArg(args, ARG_REQUEST_ID);
		String refused = writeRefusal(chatOfRequest(person, requestId), person);
		if (refused != null) {
			return SignInStartReply.create().setStatus(refused);
		}
		if (person == null) {
			return SignInStartReply.create().setStatus(STATUS_IGNORED);
		}
		AccountRuns.SignInStart start = AccountRuns.startSignIn(person, requestId);
		if (start.page() != null) {
			return SignInStartReply.create().setStatus(STATUS_OK).setUrl(start.page().toString());
		}
		if (start.failure() != null) {
			return SignInStartReply.create().setStatus(STATUS_ERROR)
				.setReason(Resources.getInstance().getString(start.failure()));
		}
		return SignInStartReply.create().setStatus(STATUS_IGNORED);
	}

	/**
	 * Answers a question of an MCP server, see {@link #CMD_ANSWER_ELICITATION}.
	 */
	@ReactCommandHandler(value = CMD_ANSWER_ELICITATION, technical = true, params = {
		@ReactParam(name = ARG_REQUEST_ID, type = "string", required = true,
			description = "The id of the question."),
		@ReactParam(name = ARG_RESPONSE, type = "string", required = true,
			description = "accepted, declined or cancelled."),
		@ReactParam(name = ARG_VALUES, type = "object",
			description = "What the user entered, by the names of the fields.")
	})
	public ElicitationReply answerElicitation(Map<String, Object> args) {
		refuseUnlessFromBrowser(ANSWER_ONLY_IN_BROWSER);
		Person person = actingPerson();
		String requestId = stringArg(args, ARG_REQUEST_ID);
		String refused = writeRefusal(chatOfRequest(person, requestId), person);
		if (refused != null) {
			return ElicitationReply.create().setStatus(refused);
		}
		if (person == null) {
			return ElicitationReply.create().setStatus(STATUS_IGNORED);
		}
		Map<String, Object> values = new HashMap<>();
		if (args.get(ARG_VALUES) instanceof Map<?, ?> entered) {
			entered.forEach((name, value) -> values.put(String.valueOf(name), value));
		}
		AccountRuns.ElicitationOutcome outcome =
			AccountRuns.answerElicitation(person, requestId, stringArg(args, ARG_RESPONSE), values);
		ElicitationReply reply = ElicitationReply.create();
		if (outcome.problems().isEmpty()) {
			return reply.setStatus(outcome.ended() ? STATUS_OK : STATUS_IGNORED);
		}
		Resources resources = Resources.getInstance();
		outcome.problems().forEach((field, problem) -> reply.putProblem(field, resources.getString(problem)));
		return reply.setStatus(STATUS_REJECTED);
	}

	/**
	 * Refuses a command of the person alone that does not come from the browser of the person, but from a
	 * script or from an agent that operates the page. Technical commands are not offered to such a
	 * consumer; this refuses one that sends them anyway.
	 *
	 * @param reason
	 *        Why the command is refused.
	 * @throws TopLogicException
	 *         The refusal, unless the command comes from the browser.
	 */
	private void refuseUnlessFromBrowser(ExecutableState reason) {
		if (!isClientDispatch()) {
			throw CommandErrors.notExecutable(reason);
		}
	}

	/**
	 * Stops the run of a chat the account may write, see {@link #CMD_CANCEL}.
	 */
	@ReactCommandHandler(value = CMD_CANCEL, params = {
		@ReactParam(name = ARG_SESSION_ID, type = "string",
			description = "The chat whose run is stopped; empty stops what this conversation runs.")
	})
	public CancelReply cancel(Map<String, Object> args) {
		Person person = actingPerson();
		String sessionId = blankToNull(stringArg(args, ARG_SESSION_ID));
		boolean cancelled = person != null
			&& writeRefusal(sessionId == null ? shownSessionId() : sessionId, person) == null
			&& AccountRuns.cancel(_runtime, person, sessionId);
		return CancelReply.create().setCancelled(cancelled);
	}

	/**
	 * Turns "auto-approve" on or off, see {@link #CMD_SET_APPROVAL_MODE}.
	 */
	@ReactCommandHandler(value = CMD_SET_APPROVAL_MODE, params = {
		@ReactParam(name = ARG_MODE, type = "string", required = true, description = "AUTO_APPROVE or MANUAL."),
		@ReactParam(name = ARG_SESSION_ID, type = "string",
			description = "The chat switched; empty for a conversation that has no chat yet.")
	})
	public ChatStatusReply setApprovalMode(Map<String, Object> args) {
		Person person = actingPerson();
		if (person == null) {
			return statusReply(STATUS_FORBIDDEN);
		}
		ApprovalMode mode;
		try {
			String name = blankToNull(stringArg(args, ARG_MODE));
			if (name == null) {
				return statusReply(STATUS_ERROR);
			}
			mode = ApprovalMode.valueOf(name);
		} catch (IllegalArgumentException ex) {
			return statusReply(STATUS_ERROR);
		}
		String sessionId = blankToNull(stringArg(args, ARG_SESSION_ID));
		if (sessionId != null) {
			String refused = writeRefusal(sessionId, person);
			if (refused != null) {
				return statusReply(refused);
			}
			ApprovalChoice.applyToChat(frames(), person, sessionId, mode);
		}
		ApprovalChoice.save(mode);
		return statusReply(STATUS_OK);
	}

	/**
	 * Records what the user thought of one answer, see {@link #CMD_RATE}.
	 *
	 * <p>
	 * The chat names the turn by its index; the rating is stored on the recorded
	 * {@link com.top_logic.ai.core.execution.model.Turn} of that index, where an evaluation reads it
	 * back. A turn that is not recorded yet cannot be rated.
	 * </p>
	 */
	@ReactCommandHandler(value = CMD_RATE, params = {
		@ReactParam(name = ARG_SESSION_ID, type = "string", required = true,
			description = "The chat the rated answer belongs to."),
		@ReactParam(name = ARG_TURN_INDEX, type = "number", required = true,
			description = "The zero-based index of the turn whose answer is rated."),
		@ReactParam(name = ARG_RATING, type = "string", description = "up, down, or empty to withdraw."),
		@ReactParam(name = ARG_NOTE, type = "string", description = "Free text the user added.")
	})
	public ChatStatusReply rate(Map<String, Object> args) {
		Person person = actingPerson();
		if (person == null) {
			return statusReply(STATUS_FORBIDDEN);
		}
		String sessionId = blankToNull(stringArg(args, ARG_SESSION_ID));
		Number turnIndex = args == null ? null : (args.get(ARG_TURN_INDEX) instanceof Number n ? n : null);
		if (sessionId == null || turnIndex == null) {
			return statusReply(STATUS_ERROR);
		}
		String refused = writeRefusal(sessionId, person);
		if (refused != null) {
			return statusReply(refused);
		}
		// The rated chat, not the one the conversation shows: a rating is no reason to switch it.
		TLObject session = ChatHistoryService.findAccessibleSession(sessionId, person, SimpleBoundCommandGroup.WRITE);
		if (session == null || !ChatHistoryService.rate(session, turnIndex.intValue(),
			blankToNull(stringArg(args, ARG_RATING)), blankToNull(stringArg(args, ARG_NOTE)))) {
			return statusReply(STATUS_ERROR);
		}
		return statusReply(STATUS_OK);
	}

	/**
	 * Starts improving the draft in the composer, see {@link #CMD_IMPROVE_PROMPT}.
	 */
	@ReactCommandHandler(value = CMD_IMPROVE_PROMPT, params = {
		@ReactParam(name = ARG_DRAFT, type = "string", required = true, description = "The draft to improve."),
		@ReactParam(name = ARG_REQUEST_ID, type = "string", required = true,
			description = "The id the result frame names.")
	})
	public ChatStatusReply improvePrompt(Map<String, Object> args) {
		Person person = actingPerson();
		if (person == null) {
			return statusReply(STATUS_FORBIDDEN);
		}
		String refused = writeRefusal(shownSessionId(), person);
		if (refused != null) {
			return statusReply(refused);
		}
		try {
			PromptImprovementProcessor.start(_improvements, stringArg(args, ARG_REQUEST_ID),
				stringArg(args, ARG_DRAFT), TLContextManager.getSubSession(),
				result -> sendTransientStateAsync(STATE_PROMPT_IMPROVED, PromptImprovedEvent.create()
					.setRequestId(result.requestId())
					.setImprovedText(result.improvedText())
					.setStatus(result.status())
					.setReason(result.reason())));
		} catch (PromptImprovementException ex) {
			if (ex.getFailure() == PromptImprovementProcessor.Failure.NO_ROOM) {
				Logger.info("Prompt improvement refused: " + ex.getMessage(), ChatControl.class);
				return statusReply(STATUS_REJECTED)
					.setReason(
						Resources.getInstance().getString(com.top_logic.ai.core.limits.I18NConstants.TOO_MANY_RUNS_IN_PROGRESS))
					;
			}
			Logger.info("Prompt improvement not started: " + ex.getMessage(), ChatControl.class);
			return statusReply(STATUS_ERROR);
		}
		return statusReply(STATUS_STARTED);
	}

	/**
	 * Cancels a prompt improvement, see {@link #CMD_CANCEL_PROMPT_IMPROVEMENT}.
	 */
	@ReactCommandHandler(value = CMD_CANCEL_PROMPT_IMPROVEMENT, params = {
		@ReactParam(name = ARG_REQUEST_ID, type = "string", required = true,
			description = "The id of the improvement to cancel.")
	})
	public CancelReply cancelPromptImprovement(Map<String, Object> args) {
		String requestId = blankToNull(stringArg(args, ARG_REQUEST_ID));
		boolean cancelled = requestId != null && _improvements.cancel(requestId);
		return CancelReply.create().setCancelled(cancelled);
	}

	/**
	 * Writes to a background subagent, see {@link #CMD_MESSAGE_SUBAGENT}.
	 */
	@ReactCommandHandler(value = CMD_MESSAGE_SUBAGENT, params = {
		@ReactParam(name = ARG_SUBAGENT_ID, type = "string", required = true, description = "The subagent's id."),
		@ReactParam(name = ARG_SESSION_ID, type = "string",
			description = "The chat whose lead started it; empty for the chat this conversation shows."),
		@ReactParam(name = ARG_PARENT_TOOL_CALL_ID, type = "string",
			description = "The lead's tool call that started it."),
		@ReactParam(name = ARG_TEXT, type = "string", required = true, description = "What the user writes.")
	})
	public SubagentMessageReply messageSubagent(Map<String, Object> args) {
		if (!isWritable(subagentChat(args))) {
			return SubagentMessageReply.create().setStatus(AccountRuns.SubagentMessageStatus.UNKNOWN.code());
		}
		AccountRuns.SubagentMessage answer = AccountRuns.messageSubagent(_runtime, actingPerson(),
			stringArg(args, ARG_SESSION_ID), stringArg(args, ARG_SUBAGENT_ID),
			stringArg(args, ARG_PARENT_TOOL_CALL_ID), stringArg(args, ARG_TEXT));
		return SubagentMessageReply.create().setStatus(answer.status().code()).setMessageId(answer.messageId());
	}

	/**
	 * Stops a background subagent, see {@link #CMD_CANCEL_SUBAGENT}.
	 */
	@ReactCommandHandler(value = CMD_CANCEL_SUBAGENT, params = {
		@ReactParam(name = ARG_SUBAGENT_ID, type = "string", required = true, description = "The subagent's id."),
		@ReactParam(name = ARG_SESSION_ID, type = "string",
			description = "The chat whose lead started it; empty for the chat this conversation shows."),
		@ReactParam(name = ARG_PARENT_TOOL_CALL_ID, type = "string",
			description = "The lead's tool call that started it.")
	})
	public CancelReply cancelSubagent(Map<String, Object> args) {
		boolean cancelled = isWritable(subagentChat(args)) && AccountRuns.cancelSubagent(_runtime, actingPerson(),
			stringArg(args, ARG_SESSION_ID), stringArg(args, ARG_SUBAGENT_ID),
			stringArg(args, ARG_PARENT_TOOL_CALL_ID));
		return CancelReply.create().setCancelled(cancelled);
	}

	/**
	 * Attaches the uploaded files to the message being written in this conversation.
	 *
	 * <p>
	 * The files are attached in the chat session the form part {@link #UPLOAD_SESSION_PART} names -
	 * in the new conversation the control shows when it names none - and only when the account may
	 * write that session, or begin that conversation ({@link #changeRefusal(String, Person)}). A file
	 * the message cannot carry - of a type, a size or one file more than the {@link AttachmentPolicy}
	 * of that chat's answerer allows, see {@link #attachmentPolicy(String, Person)} - is not
	 * attached; the {@link AttachmentUploadReply} says why, one sentence per file. The files attached
	 * are in the snapshot of every chat control of the account showing the conversation, and a
	 * {@link ConversationFrames#DRAFT} frame tells them.
	 * </p>
	 */
	@Override
	public AttachmentUploadReply handleUpload(DisplayContext context, Collection<jakarta.servlet.http.Part> parts) {
		Person person = actingPerson();
		String sessionId = blankToNull(uploadSession(parts));
		if (person == null || changeRefusal(sessionId, person) != null) {
			return null;
		}
		ConversationRuntime runtime = runtimeFor(sessionId);
		if (runtime == null) {
			return null;
		}
		ChatAttachments attachments = runtime.attachments(person);
		AttachmentPolicy policy = attachmentPolicy(sessionId, person);
		List<String> refused = new ArrayList<>();
		for (jakarta.servlet.http.Part part : parts) {
			if (!UploadSupport.FILE_PART.equals(part.getName())) {
				continue;
			}
			String fileName = blankToDefault(part.getSubmittedFileName(), UPLOAD_FILE_NAME);
			byte[] content;
			try (InputStream in = part.getInputStream()) {
				content = in.readAllBytes();
			} catch (IOException ex) {
				throw new UncheckedIOException("Failed to read the attachment '" + fileName + "'.", ex);
			}
			ResKey refusal = attachments.add(fileName, part.getContentType(), content, policy);
			if (refusal != null) {
				refused.add(Resources.getInstance().getString(refusal));
				UploadSupport.addFailure(new TopLogicException(refusal));
			}
		}
		return AttachmentUploadReply.create().setReason(refused);
	}

	/** The text of the upload's {@link #UPLOAD_SESSION_PART}, <code>null</code> when it has none. */
	private static String uploadSession(Collection<jakarta.servlet.http.Part> parts) {
		for (jakarta.servlet.http.Part part : parts) {
			if (UPLOAD_SESSION_PART.equals(part.getName())) {
				try (InputStream in = part.getInputStream()) {
					return new String(in.readAllBytes(), StandardCharsets.UTF_8);
				} catch (IOException ex) {
					throw new UncheckedIOException("Failed to read the chat of an upload.", ex);
				}
			}
		}
		return null;
	}

	/**
	 * Which files a message may carry in the given chat: the {@link AttachmentPolicy} of its answerer.
	 *
	 * <p>
	 * The size limit an upload is held to before it is read ({@link #maxUploadSize()}) is the
	 * application-wide one: it is asked before the upload names its chat, and the backends a
	 * {@link ConversationBackendService} may name are not known in advance. The policy's
	 * {@link AttachmentPolicy#maxFileSize()} is checked by
	 * {@link ChatAttachments#add(String, String, byte[], AttachmentPolicy)}, file by file.
	 * </p>
	 *
	 * @param sessionId
	 *        The chat; <code>null</code> for the one the next send creates, answered by whoever
	 *        answers a conversation about the element's subject.
	 * @param person
	 *        The account, who may write the chat.
	 */
	private AttachmentPolicy attachmentPolicy(String sessionId, Person person) {
		BackendFeatures features = sessionId == null
			? newChatFeatures(_offers.subject(), _offers.subjectFactory())
			: featuresOf(ChatTranscripts.backendOf(
				ChatSessionIds.accessibleSession(sessionId, person, SimpleBoundCommandGroup.WRITE)));
		return ConversationBackendService.attachmentPolicy(features);
	}

	/** The answer to a send that went to {@link ChatProcessor#sendMessage}. */
	private static ChatSendReply sendResult(ChatProcessor.SendResult result) {
		if (result.isRejected()) {
			// Neither forbidden nor broken: this installation has no room for the run right now, and
			// the browser shows the sentence rather than a failure.
			return status(STATUS_REJECTED).setReason(result.getReason());
		}
		if (result.getTaskId() == null) {
			return status(result.isBusy() ? STATUS_BUSY : STATUS_ERROR);
		}
		return status(STATUS_PROCESSING).setFiles(MessageFiles.describe(result.getFiles()));
	}

	private static ChatSendReply status(String status) {
		return ChatSendReply.create().setStatus(status);
	}

	private static ChatStatusReply statusReply(String status) {
		return ChatStatusReply.create().setStatus(status);
	}

	private static ChatSendReply refused(SendRefusal refusal) {
		return status(refusal.status()).setReason(refusal.reason());
	}

	/** The turn settings a send, an edit or a regenerate names. */
	private static ChatProcessor.ChatRunOptions runOptions(Map<String, Object> args, String effort) {
		return new ChatProcessor.ChatRunOptions(
			blankToNull(stringArg(args, ARG_AGENT)),
			blankToNull(stringArg(args, ARG_MODEL)),
			Boolean.TRUE.equals(args == null ? null : args.get(ARG_MCP_OVERRIDE)),
			stringsArg(args, ARG_MCP_SERVERS),
			effort);
	}

	/** The display name of the acting account. */
	private static String userName(Person person) {
		String name = person.getName();
		return name == null ? ANONYMOUS_NAME : name;
	}

	/** The files a message takes over from the one it replaces, as an {@link AttachmentPolicy} looks at them. */
	private static List<AttachmentPolicy.MessageFile> filesOf(ChatProcessor.Replacement replacement) {
		return replacement.files().stream()
			.map(file -> new AttachmentPolicy.MessageFile(file.name(), file.size())).toList();
	}

	/** The files the user sent with the message of a turn. */
	private static List<Part.FilePart> userFilesOf(Turn turn) {
		return turn.userParts().stream()
			.filter(Part.FilePart.class::isInstance).map(Part.FilePart.class::cast).toList();
	}

	/** The text the user contributed to a turn, joined over its parts. */
	private static String userTextOf(Turn turn) {
		StringBuilder text = new StringBuilder();
		for (Part part : turn.userParts()) {
			if (part instanceof Part.TextPart textPart) {
				if (text.length() > 0) {
					text.append('\n');
				}
				text.append(textPart.text());
			}
		}
		return text.toString();
	}

	/**
	 * The signed-in account acting, <code>null</code> for a window nobody is signed in to: the chat
	 * has no anonymous mode.
	 */
	private static Person actingPerson() {
		if (TLContext.isAnonymous()) {
			return null;
		}
		return currentPerson();
	}

	/**
	 * What a data key names, or <code>null</code> - answered as not found - for a key that names
	 * nothing the acting account may read.
	 *
	 * <p>
	 * A key is {@link #DATA_SESSION} or {@link #DATA_SUBAGENT}, answered with the transcript as
	 * JSON ({@link ChatSessionDetailResponse}), {@link #DATA_SCREENSHOT}, answered with the
	 * picture, {@link #DATA_FILE}, answered with the file of a message, or
	 * {@link #DATA_ARCHIVED_PAGE}, answered with the copy as an HTML page; each is followed by the ids
	 * it names, each URL-encoded after a {@link #DATA_KEY_SEPARATOR}. An id that is not encoded
	 * correctly names nothing.
	 * </p>
	 */
	@Override
	public BinaryData getDownloadData(String key) {
		if (key == null) {
			return null;
		}
		String[] parts = key.split(DATA_KEY_SEPARATOR, -1);
		String[] ids = new String[parts.length - 1];
		for (int n = 0; n < ids.length; n++) {
			ids[n] = decode(parts[n + 1]);
			if (ids[n] == null) {
				return null;
			}
		}
		advanceSessionRevision();
		Person person = currentPerson();
		if (DATA_SCREENSHOT.equals(parts[0]) && ids.length == 1) {
			return screenshot(person, ids[0]);
		}
		if (DATA_ARCHIVED_PAGE.equals(parts[0]) && ids.length == 1) {
			return archivedPage(person, ids[0]);
		}
		if (DATA_FILE.equals(parts[0]) && ids.length == 1) {
			return MessageFiles.content(person, ids[0]);
		}
		ConversationRuntime runtime = _runtime;
		if (DATA_RUN_STATE.equals(parts[0]) && ids.length == 1) {
			return runState(runtime, person, ids[0]);
		}
		ChatSessionDetailResponse data;
		try {
			if (DATA_SESSION.equals(parts[0]) && ids.length == 1) {
				data = ChatTranscripts.sessionDetail(runtime, person, ids[0]);
			} else if (DATA_SUBAGENT.equals(parts[0]) && (ids.length == 1 || ids.length == 2)) {
				data = ChatTranscripts.subagentTranscript(runtime, person, ids[0],
					ids.length == 2 ? ids[1] : null);
			} else {
				data = null;
			}
		} catch (IOException ex) {
			Logger.error("Failed to read the transcript '" + key + "'.", ex, ChatControl.class);
			return null;
		}
		if (data == null) {
			return null;
		}
		return BinaryDataFactory.createBinaryData(DtoMapper.toJson(data).getBytes(StandardCharsets.UTF_8),
			CONTENT_TYPE_JSON);
	}

	/**
	 * A file of a message is displayed by the browser only if it is a picture, see
	 * {@link MessageFiles#isPicture(BinaryData)}: any other file, an HTML page or an SVG drawing for
	 * example, would run with the origin of the application.
	 */
	@Override
	public boolean isAttachment(String key, BinaryData data) {
		return key != null && key.startsWith(DATA_FILE + DATA_KEY_SEPARATOR) && !MessageFiles.isPicture(data);
	}

	/**
	 * The run state of the chat with the given id, when it is the one the control shows; otherwise
	 * <code>null</code>, which is also the answer for a chat the account may not read.
	 */
	private static BinaryData runState(ConversationRuntime runtime, Person person, String sessionId) {
		if (runtime == null || !sessionId.equals(runtime.sessionId())
			|| ChatSessionIds.accessibleSession(sessionId, person, SimpleBoundCommandGroup.READ) == null) {
			return null;
		}
		return BinaryDataFactory.createBinaryData(
			DtoMapper.toJson(RunStateFrame.of(runtime, person)).getBytes(StandardCharsets.UTF_8),
			CONTENT_TYPE_JSON);
	}

	/**
	 * The picture of the screenshot with the given id, or <code>null</code> when there is none the
	 * account may see.
	 *
	 * <p>
	 * One answer for "no such screenshot" and for "not yours": the difference would tell a caller
	 * which ids exist. A stored type that is no image is not served either, so that bytes a browser
	 * would render as a document never reach this application's origin.
	 * </p>
	 */
	private static BinaryData screenshot(Person person, String id) {
		if (!ScreenshotService.Module.INSTANCE.isActive()) {
			return null;
		}
		Screenshot screenshot = ScreenshotService.getInstance().findById(id).orElse(null);
		if (!ScreenshotService.mayRead(screenshot, person)) {
			return null;
		}
		BinaryDataSource image = screenshot.getImage();
		if (image == null) {
			return null;
		}
		String contentType = image.getContentType();
		if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
			return null;
		}
		return image.toData();
	}

	/**
	 * The copy kept under the given handle as an HTML page, or <code>null</code> when there is none
	 * the account may see; unknown and foreign handles are answered alike.
	 */
	private static BinaryData archivedPage(Person person, String handle) {
		if (!PageArchive.Module.INSTANCE.isActive()) {
			return null;
		}
		ArchivedPage page = PageArchive.getInstance().findByHandle(handle).orElse(null);
		if (!PageArchive.mayRead(page, person)) {
			return null;
		}
		return ArchivedPageView.file(page);
	}

	/**
	 * Advances the window's view of the knowledge base to the latest commit before a transcript is
	 * read: a run records its transcript on the writer thread of the {@code AgentExecutionStore}, and
	 * the window's stable view would otherwise not include what it recorded since the window's last
	 * command.
	 *
	 * <p>
	 * The data request is a sanctioned point for that: it runs no command, opens no transaction and
	 * renders nothing.
	 * </p>
	 */
	private static void advanceSessionRevision() {
		if (ThreadContextManager.getInteraction() == null) {
			return;
		}
		try {
			HistoryUtils.updateSessionRevision();
		} catch (RuntimeException ex) {
			Logger.error("Could not advance session revision.", ex, ChatControl.class);
		}
	}

	/** The decoded id, or <code>null</code> for one that is not URL-encoded correctly. */
	private static String decode(String part) {
		try {
			return URLDecoder.decode(part, StandardCharsets.UTF_8);
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}

	/**
	 * Whether the given conversation may be written in this control, apart from the rights of the
	 * acting account.
	 *
	 * <p>
	 * For an existing session, the rights are decided by the model-based security; this narrows them
	 * for reasons that are none of the rights, e.g. a conversation about an object that has been
	 * archived. For a new conversation, it decides whether the account may begin one about the given
	 * subject. A control that offers no such setting writes every session the account may write and
	 * begins every new conversation.
	 * </p>
	 *
	 * @param session
	 *        The session: a {@link TLObject#tTransient() transient} one for a new conversation,
	 *        <code>null</code> for a new one in a control without a {@link #draft() draft}.
	 * @param subject
	 *        What the conversation is about: the subject of the session, for a new conversation the
	 *        object it would be created about; <code>null</code> for none.
	 */
	protected boolean isWritable(TLObject session, TLObject subject) {
		return true;
	}

	/**
	 * Whether the given existing session may be written in this control, apart from the rights of the
	 * acting account, see {@link #isWritable(TLObject, TLObject)}.
	 */
	private boolean isWritable(TLObject session) {
		return isWritable(session, subjectOf(session));
	}

	/**
	 * The object the given session is about, <code>null</code> for none.
	 */
	protected static TLObject subjectOf(TLObject session) {
		return session == null ? null
			: (TLObject) session.tValue(TlAiExecutionFactory.getSubjectAgentSessionAttr());
	}

	/**
	 * The new conversation the first message is sent into, a {@link TLObject#tTransient() transient}
	 * {@code tl.ai.execution:AgentSession} on the {@code input} channel; <code>null</code> when this
	 * control shows none.
	 */
	protected TLObject draft() {
		TLObject session = shownSession();
		return session != null && session.tTransient() ? session : null;
	}

	/**
	 * Whether this control is in a state to begin a new conversation, apart from what
	 * {@link #isWritable(TLObject, TLObject)} says about it.
	 */
	protected boolean mayBegin() {
		return true;
	}

	/**
	 * What a conversation begun now is about: the subject of the {@link #draft() draft}, else what the
	 * control offers as its {@link ChatWindowOffers#subject() subject}; <code>null</code> for nothing.
	 */
	private TLObject newSubject() {
		TLObject ofDraft = subjectOf(draft());
		return ofDraft == null ? _offers.subject() : ofDraft;
	}

	/**
	 * The title of a conversation begun now: the one of the {@link #draft() draft}, else the one taken
	 * from its first message.
	 */
	private String newTitle(String message) {
		TLObject draft = draft();
		Object ofDraft = draft == null ? null : draft.tValue(TlAiExecutionFactory.getTitleAgentSessionAttr());
		String title = blankToNull((String) ofDraft);
		return title == null ? ChatTitles.provisional(message) : title;
	}

	/**
	 * What a command that changes the conversation the next send creates answers,
	 * <code>null</code> when it may go ahead.
	 *
	 * <p>
	 * {@link #STATUS_FORBIDDEN} when the conversation may not be
	 * {@link #isWritable(TLObject, TLObject) begun} here about its {@link #newSubject() subject}, or
	 * when this control shows no new conversation ({@link #mayBegin()}).
	 * </p>
	 */
	private String newConversationRefusal() {
		return mayBegin() && isWritable(draft(), newSubject()) ? null : STATUS_FORBIDDEN;
	}

	/**
	 * Whether the given account may change the given session in this control: it has
	 * {@link SimpleBoundCommandGroup#WRITE} on it and the session {@link #isWritable(TLObject, TLObject)
	 * is writable} here.
	 */
	protected final boolean mayWrite(Person person, TLObject session) {
		return ChatHistoryService.isAllowed(person, session, SimpleBoundCommandGroup.WRITE) && isWritable(session);
	}

	/**
	 * What a command that changes the given chat answers, <code>null</code> when it may go ahead.
	 *
	 * <p>
	 * {@link #STATUS_NOT_FOUND} for a chat the account may not even read, exactly as for an id that
	 * names nothing, so that the answer says nothing about which ids exist; {@link #STATUS_FORBIDDEN}
	 * for a chat it may read but not {@link #mayWrite(Person, TLObject) write} here. A command that
	 * names no chat may go ahead; whether the conversation the next send creates may be changed is
	 * {@link #newConversationRefusal()}.
	 * </p>
	 *
	 * @param sessionId
	 *        The chat the command changes, <code>null</code> or empty for none.
	 * @param person
	 *        The acting account.
	 */
	protected final String writeRefusal(String sessionId, Person person) {
		if (sessionId == null || sessionId.isBlank()) {
			return null;
		}
		TLObject session = ChatHistoryService.findAnySessionById(sessionId);
		if (session != null && mayWrite(person, session)) {
			return null;
		}
		if (session != null && ChatHistoryService.isAllowed(person, session, SimpleBoundCommandGroup.READ)) {
			return STATUS_FORBIDDEN;
		}
		return STATUS_NOT_FOUND;
	}

	/**
	 * What a command that changes the given chat, or the conversation the next send creates, answers;
	 * <code>null</code> when it may go ahead.
	 *
	 * @param sessionId
	 *        The chat the command changes, <code>null</code> for the conversation the next send
	 *        creates.
	 * @param person
	 *        The acting account.
	 * @see #writeRefusal(String, Person)
	 * @see #newConversationRefusal()
	 */
	private String changeRefusal(String sessionId, Person person) {
		return sessionId == null ? newConversationRefusal() : writeRefusal(sessionId, person);
	}

	/** Whether the given existing session, if there is one, may be written in this control. */
	private boolean isWritable(String sessionId) {
		TLObject session = sessionId == null ? null : ChatHistoryService.findAnySessionById(sessionId);
		return session == null || isWritable(session);
	}

	/** The chat a subagent command names: the named one, or the one this window shows. */
	private String subagentChat(Map<String, Object> args) {
		String named = blankToNull(stringArg(args, ARG_SESSION_ID));
		return named != null ? named : shownSessionId();
	}

	/** The id of the stored conversation the control shows, <code>null</code> for none. */
	private String shownSessionId() {
		ConversationRuntime runtime = _runtime;
		return runtime == null ? null : runtime.sessionId();
	}

	/**
	 * The runtime a command about the given chat acts on: the named chat's, else the one of the new
	 * conversation the control shows; <code>null</code> when it shows none.
	 */
	private ConversationRuntime runtimeFor(String sessionId) {
		if (sessionId != null) {
			return ConversationRuntimes.of(sessionId);
		}
		ConversationRuntime runtime = _runtime;
		return runtime != null && runtime.sessionId() == null ? runtime : null;
	}

	/** Where a run started by a command of this control comes from. */
	private static RunOrigin origin(Person person) {
		return RunOrigin.window(TLContextManager.getSubSession(), person);
	}

	/** The chat of the run of the given account that waits for the given request, if any. */
	private static String chatOfRequest(Person person, String requestId) {
		PendingInteractionRegistry.Waiting waiting = PendingInteractionRegistry.findWaiting(person, requestId);
		ChatState chat = waiting == null ? null : waiting.chat();
		return chat == null ? null : chat.sessionId();
	}

	/** The acting account. */
	protected static Person currentPerson() {
		TLContext context = TLContext.getContext();
		return context == null ? null : context.getPerson();
	}

	private static String stringArg(Map<String, Object> args, String key) {
		Object value = args == null ? null : args.get(key);
		return value instanceof String text ? text : null;
	}

	private static List<String> stringsArg(Map<String, Object> args, String key) {
		Object value = args == null ? null : args.get(key);
		if (!(value instanceof Collection<?> values)) {
			return List.of();
		}
		List<String> result = new ArrayList<>(values.size());
		for (Object element : values) {
			if (element instanceof String text) {
				result.add(text);
			}
		}
		return result;
	}

	/** The given value trimmed, or <code>null</code> for a value that is empty or only blanks. */
	protected static String blankToNull(String value) {
		return blankToDefault(value, null);
	}

	/** The given value, or the fallback for a value that is empty or only blanks. */
	protected static String blankToDefault(String value, String fallback) {
		if (value == null) {
			return fallback;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? fallback : trimmed;
	}
}
