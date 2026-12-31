/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.engine;

import java.io.StringReader;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.RuntimeCategory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.bpe.BPEUtil;
import com.top_logic.bpe.bpml.display.RuleType;
import com.top_logic.bpe.bpml.model.BoundaryEvent;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.Edge;
import com.top_logic.bpe.bpml.model.EndEvent;
import com.top_logic.bpe.bpml.model.Event;
import com.top_logic.bpe.bpml.model.EventDefinition;
import com.top_logic.bpe.bpml.model.ExclusiveGateway;
import com.top_logic.bpe.bpml.model.FlowSource;
import com.top_logic.bpe.bpml.model.FlowTarget;
import com.top_logic.bpe.bpml.model.IntermediateCatchEvent;
import com.top_logic.bpe.bpml.model.IntermediateEvent;
import com.top_logic.bpe.bpml.model.IntermediateThrowEvent;
import com.top_logic.bpe.bpml.model.MessageEventDefinition;
import com.top_logic.bpe.bpml.model.MessageFlow;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.bpml.model.ParallelGateway;
import com.top_logic.bpe.bpml.model.Process;
import com.top_logic.bpe.bpml.model.SendTask;
import com.top_logic.bpe.bpml.model.SequenceFlow;
import com.top_logic.bpe.bpml.model.ServiceTask;
import com.top_logic.bpe.bpml.model.StartEvent;
import com.top_logic.bpe.bpml.model.Task;
import com.top_logic.bpe.bpml.model.TimerEventDefinition;
import com.top_logic.bpe.execution.model.ProcessExecution;
import com.top_logic.bpe.execution.model.TlBpeExecutionFactory;
import com.top_logic.bpe.execution.model.Token;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.parser.ParseException;
import com.top_logic.model.search.expr.parser.SearchExpressionParser;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Service executing the automatic steps of {@link ProcessExecution}s.
 * 
 * <p>
 * The engine evaluates queries against the knowledge base and model of the running application.
 * Therefore, it lives as long as these services and is restarted together with them.
 * </p>
 * 
 * @author     <a href="mailto:fma@top-logic.com">fma</a>
 */
@ServiceDependencies({
	PersistencyLayer.Module.class,
	ModelService.Module.class,
	SearchBuilder.Module.class,
})
@Label("Process execution engine")
@ServiceCategory.Of(RuntimeCategory.class)
public class ExecutionEngine extends ManagedClass {

	private final QueryExecutor _activeExecutions;

	private final WorkflowChangeObserver _workflowObserver = new WorkflowChangeObserver();

	/**
	 * The {@link ExecutionEngine} service of the running application.
	 */
	public static ExecutionEngine getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Creates a {@link ExecutionEngine} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ExecutionEngine(InstantiationContext context, ServiceConfiguration<ExecutionEngine> config) {
		super(context, config);

		try {
			Expr expr = new SearchExpressionParser(
				new StringReader(
					"""
					all(`tl.bpe.execution:ProcessExecution`)
						.filter(e -> $e.get(`tl.bpe.execution:ProcessExecution#executionState`) == `tl.bpe.execution:ExecutionState#RUNNING`)
					""")).expr();
			_activeExecutions = QueryExecutor.compile(expr);
			// Process-execution logic runs partly in a userless scheduler context (ProcessTimerTask in
			// a system context) and is system logic that must operate on the full process data
			// regardless of who triggered it; therefore security is switched off.
			_activeExecutions.disableSecurity();
		} catch (ParseException ex) {
			throw new UnreachableAssertion(ex);
		}
	}

	@Override
	protected void startUp() {
		super.startUp();
		PersistencyLayer.getKnowledgeBase().addUpdateListener(_workflowObserver);
	}

	@Override
	protected void shutDown() {
		PersistencyLayer.getKnowledgeBase().removeUpdateListener(_workflowObserver);
		super.shutDown();
	}

	/**
	 * All active {@link ProcessExecution}s.
	 */
	public Collection<ProcessExecution> getAllExecutions() {
		@SuppressWarnings("unchecked")
		Collection<ProcessExecution> allExecutions = (Collection<ProcessExecution>) _activeExecutions.execute();
		return allExecutions;
	}

	/**
	 * Performs all automatic actions that are due to execution.
	 */
	public void update(ProcessExecution execution) {
		int step = 0;

		boolean changed;
		do {
			step++;
			if (step > 1000) {
				throw new RuntimeException(
					"More than 1000 steps performed. Cannot complete update for " + execution + ".");
			}

			changed = false;
			for (Token token : getAutomaticTokens(execution)) {
				boolean anyChange = doExecute(execution, token);
				if (anyChange) {
					Logger.info("Completed " + token.getNode() + " for " + execution + ".", ExecutionEngine.class);

					// Break after first change because some tokens may become inactive during
					// execution.
					changed = true;
					break;
				}
			}
		} while (changed);
	}

	/**
	 * The active {@link Token}s of the given {@link ProcessExecution} that are processed without a
	 * user.
	 */
	static List<? extends Token> getAutomaticTokens(ProcessExecution execution) {
		Set<? extends Token> userRelevant = execution.getUserRelevantTokens();
		return execution.getActiveTokens().stream().filter(t -> !userRelevant.contains(t)).toList();
	}

	/**
	 * Why a process can never leave the given {@link Node}, because nothing triggers it.
	 *
	 * <p>
	 * A user cannot choose such a node as next step. When an automatic step leads to it, only this
	 * branch of the process waits.
	 * </p>
	 *
	 * @return <code>null</code>, if there is no problem.
	 */
	static ResKey getTriggerProblem(ProcessExecution execution, Node node) {
		if (node instanceof IntermediateThrowEvent event) {
			return event.getDefinition() instanceof MessageEventDefinition
				&& getFlowForSource(execution, event) == null
					? I18NConstants.ERROR_NO_MESSAGE_FLOW__EVENT.fill(name(node))
					: null;
		}
		if (node instanceof IntermediateEvent && getTimer(node) == null) {
			return I18NConstants.ERROR_NO_TRIGGER__EVENT.fill(name(node));
		}
		return null;
	}

	/**
	 * Why a {@link Token} at the given {@link Node} is never processed.
	 *
	 * @return The {@link #getTriggerProblem(ProcessExecution, Node) missing trigger}, or a timer that
	 *         never expires. <code>null</code>, if there is no problem.
	 */
	private static ResKey getWaitProblem(ProcessExecution execution, Node node) {
		TimerEventDefinition timer = getTimer(node);
		if (timer != null && timer.getDelayInMillis() == null) {
			return I18NConstants.ERROR_TIMER_WITHOUT_DELAY__EVENT.fill(name(node));
		}
		return getTriggerProblem(execution, node);
	}

	/**
	 * The timer a process waits for at the given {@link Node}, <code>null</code> if there is none.
	 */
	private static TimerEventDefinition getTimer(Node node) {
		if ((node instanceof StartEvent || node instanceof BoundaryEvent || node instanceof IntermediateCatchEvent)
			&& ((Event) node).getDefinition() instanceof TimerEventDefinition timer) {
			return timer;
		}
		return null;
	}

	private static String name(Node node) {
		return StringServices.isEmpty(node.getName()) ? node.getExtId() : node.getName();
	}

	/**
	 * The date from which on the given automatic {@link Token} can be processed.
	 *
	 * @return For a timer, the date at which it expires. For all other tokens, the date of their
	 *         creation. <code>null</code>, if the token is not yet stored, or if the process can never
	 *         continue there.
	 */
	public static Date getDueDate(Token token) {
		Node node = token.getNode();
		if (getWaitProblem(token.getProcessExecution(), node) != null) {
			return null;
		}
		Date created = token.tCreationDate();
		TimerEventDefinition timer = getTimer(node);
		if (created == null || timer == null) {
			return created;
		}
		return new Date(created.getTime() + timer.getDelayInMillis());
	}

	/**
	 * Whether the {@link #getDueDate(Token) date} of the given {@link Token} is reached at the given
	 * time.
	 */
	public static boolean isDue(Token token, Date now) {
		Date date = getDueDate(token);
		return date != null && !now.before(date);
	}

	/**
	 * Executes the given {@link Token} of the given {@link ProcessExecution}.
	 * 
	 * <p>
	 * Checks whether anything can be performed for the token and performs it.
	 * </p>
	 * 
	 * @return Whether the given {@link Token} was consumed.
	 */
	private boolean doExecute(ProcessExecution processExecution, Token token) {
		Node node = token.getNode();
		if (node instanceof ParallelGateway) {
			ParallelGateway parallelGateway = (ParallelGateway) node;
			if (checkForCompletion(processExecution, parallelGateway)) {
				handleCompletion(processExecution, parallelGateway);
				return true;
			}
		}
		else if (node instanceof ExclusiveGateway exclusiveGateway) {

			Node nextNode = calculateNextNode(exclusiveGateway, processExecution);
			if (nextNode != null) {
				move(processExecution, token, nextNode);
				return true;
			}
		}
		else if (node instanceof StartEvent) {
			StartEvent startEvent = (StartEvent) node;
			EventDefinition definition = startEvent.getDefinition();
			if (definition instanceof TimerEventDefinition) {
				return handleTimerEvent(processExecution, startEvent, token);
			} else {
				handleStartEvent(processExecution, (StartEvent) node, token);
				return true;
			}
		}
		else if (node instanceof EndEvent) {
			handleEndEvent(processExecution);
			return true;
		}
		else if (node instanceof BoundaryEvent) {
			BoundaryEvent event = (BoundaryEvent) node;

			if (getTaskTokens(processExecution, token).isEmpty()) {
				// The task the event accompanies is not active any more.
				complete(processExecution, token);
			} else if (event.getDefinition() instanceof TimerEventDefinition) {
				return handleTimerEvent(processExecution, event, token);
			}
		}
		else if (node instanceof SendTask) {
			executeSendTask(processExecution, (SendTask) node, token);
			return true;
		}
		else if (node instanceof ServiceTask) {
			executeServiceTask(processExecution, (ServiceTask) node, token);
			return true;
		}
		else if (node instanceof IntermediateThrowEvent) {
			IntermediateThrowEvent event = (IntermediateThrowEvent) node;
			if (getTriggerProblem(processExecution, event) != null) {
				return false;
			}
			if (event.getDefinition() instanceof MessageEventDefinition) {
				sendMessage(processExecution, event);
			}
			createNextTokens(processExecution, event, token);
			return true;
		}
		else if (node instanceof IntermediateCatchEvent event) {
			return handleTimerEvent(processExecution, event, token);
		}

		return false;
	}

	private void sendMessage(ProcessExecution processExecution, IntermediateThrowEvent event) {
		// find the Flow
		MessageFlow flow = getFlowForSource(processExecution, event);
		FlowTarget flowTarget = flow.getTarget();

		// create new ProcessExecution
		if (flowTarget instanceof StartEvent) {
			StartEvent startEvent = (StartEvent) flowTarget;
			ProcessExecution execution = createProcessModel(startEvent);
			execution.setCollaboration(processExecution.getCollaboration());
			execution.setProcess(startEvent.getProcess());
			TLStructuredType tType = execution.tType();
			// connect the origin ProcessExecution with the new one

			SearchExpression connectExpession = flow.getConnectExpession();
			if (connectExpession != null) {
				calculate(connectExpession, processExecution, execution);
			}

			// init the new one
			init(execution, startEvent);
		}
	}

	private static MessageFlow getFlowForSource(ProcessExecution processExecution, FlowSource source) {
		Collaboration collaboration = processExecution.getCollaboration();
		if (collaboration == null) {
			return null;
		}
		for (MessageFlow flow : collaboration.getMessageFlows()) {
			if (flow.getSource() == source) {
				return flow;
			}
		}
		return null;
	}

	/**
	 * The active {@link Token}s of the task whose pass the given {@link Token} at a
	 * {@link BoundaryEvent} belongs to.
	 *
	 * <p>
	 * A process may be at the same task several times: in parallel branches, or because an event at
	 * the boundary of the task leads back to it without cancelling it. The tokens of a pass are
	 * created together, therefore they have the same {@link Token#getPrevious() previous} tokens.
	 * </p>
	 *
	 * @return More than one token only if several edges lead from the previous node to the task.
	 */
	private static List<Token> getTaskTokens(ProcessExecution processExecution, Token boundaryToken) {
		Task task = ((BoundaryEvent) boundaryToken.getNode()).getAttachedTo();
		return getActiveTokens(processExecution, node -> node == task, boundaryToken.getPrevious());
	}

	/**
	 * The active {@link Token}s at matching {@link Node}s that have the given
	 * {@link Token#getPrevious() previous} tokens.
	 */
	private static List<Token> getActiveTokens(ProcessExecution processExecution, Predicate<Node> filter,
			Set<? extends Token> previous) {
		return processExecution.getActiveTokens().stream()
			.filter(token -> filter.test(token.getNode()) && token.getPrevious().equals(previous))
			.<Token> map(token -> token)
			.toList();
	}

	private void executeSendTask(ProcessExecution processExecution, SendTask sendTask, Token previousToken) {
		BPMailer mailer = new BPMailer(previousToken, processExecution, sendTask);
		mailer.sendMail();

		createNextTokens(processExecution, sendTask, previousToken);
	}

	private void executeServiceTask(ProcessExecution processExecution, ServiceTask serviceTask, Token previousToken) {
		SearchExpression action = serviceTask.getAction();

		if (action != null) {
			calculate(action, processExecution);
		}

		createNextTokens(processExecution, serviceTask, previousToken);
	}

	private boolean handleTimerEvent(ProcessExecution processExecution, Event event,
			Token previousToken) {
		if (!isDue(previousToken, new Date())) {
			return false;
		}
		createNextTokens(processExecution, event, previousToken);
		return true;
	}

	private void handleStartEvent(ProcessExecution processExecution, StartEvent startEvent, Token previousToken) {
		createNextTokens(processExecution, startEvent, previousToken);
	}

	private void createNextTokens(ProcessExecution processExecution, Node current, Token previousToken) {
		createNextTokens(processExecution, current, BPEUtil.asSet(previousToken));
	}

	/**
	 * Leaves the given {@link Node} on all its outgoing edges.
	 *
	 * @param previousTokens
	 *        The tokens at the given node, they are completed.
	 */
	private static void createNextTokens(ProcessExecution processExecution, Node current,
			Set<Token> previousTokens) {
		for (Edge edge : current.getOutgoing()) {
			arrive(processExecution, edge.getTarget(), previousTokens);
		}
		for (Token previousToken : previousTokens) {
			leave(processExecution, previousToken);
		}
	}

	/**
	 * Creates the active {@link Token}s for a process that arrives at the given {@link Node}: one for
	 * the node and one for each {@link BoundaryEvent} attached to it.
	 *
	 * @param previousTokens
	 *        The tokens from which the process arrives, they are not completed.
	 * @return The token for the given node.
	 */
	private static Token arrive(ProcessExecution processExecution, Node node, Set<Token> previousTokens) {
		Token result = createActiveToken(processExecution, node, previousTokens);
		for (BoundaryEvent event : boundaryEvents(node)) {
			createActiveToken(processExecution, event, previousTokens);
		}
		return result;
	}

	private static Token createActiveToken(ProcessExecution processExecution, Node node,
			Set<Token> previousTokens) {
		Token result = BPEUtil.createToken(processExecution, node);
		result.setPrevious(previousTokens);
		activate(processExecution, result);
		return result;
	}

	/**
	 * a set with all nodes for which also a token must be created if a token on the given
	 *         node is set
	 */
	private static Set<? extends BoundaryEvent> boundaryEvents(Node node) {
		if (node instanceof Task task) {
			return task.getBoundaryEvents();
		} else {
			return Collections.emptySet();
		}
	}

	/**
	 * returns the target of the first edge for which the configured rule is true
	 */
	private Node calculateNextNode(ExclusiveGateway exclusiveGateway, ProcessExecution processExecution) {
		Set<? extends Edge> outgoing = exclusiveGateway.getOutgoing();
		SequenceFlow defaultFlow = exclusiveGateway.getDefaultFlow();
		for (Edge edge : outgoing) {
			if (edge == defaultFlow) {
				continue;
			}
			if (edge instanceof SequenceFlow sf && sf.getRule() != null) {
				// The first edge whose blocking conditions all hold is taken, warnings are ignored.
				if (FlowConditions.holds(edge, processExecution, RuleType.DEFAULT, RuleType.HIDDEN)) {
					return edge.getTarget();
				}
			}
		}
		if (defaultFlow != null) {
			return defaultFlow.getTarget();
		}
		return null;
	}

	/**
	 * evaluates the given rule in the context of the given {@link ProcessExecution} When the result
	 * of the evaluation is a {@link Boolean}, the boolean value of it is returned If the value is
	 * not a {@link Boolean}, false is returned
	 * 
	 * @return the boolean value of the evaluation of the rule
	 */
	public boolean calculateBoolean(SearchExpression rule, ProcessExecution processExecution) {
		Object result = calculate(rule, processExecution);
		if (result instanceof Boolean) {
			return (Boolean) result;
		}
		return false;
	}


	/**
	 * evaluates the given rule in the context of the given context objects
	 * 
	 * @return result of evaluation
	 */
	public Object calculate(SearchExpression rule, Object... contextObjects) {
		return compileWithoutSecurity(rule).execute(contextObjects);
	}

	/**
	 * Compiles the given engine expression with security switched off.
	 *
	 * <p>
	 * Process-execution logic runs partly in a userless scheduler context (see
	 * {@link ProcessTimerTask}) where a security check would be denied for lack of a current user, and
	 * is system logic that must operate on the full process data regardless of who triggered it.
	 * </p>
	 */
	private static QueryExecutor compileWithoutSecurity(SearchExpression rule) {
		QueryExecutor executor = QueryExecutor.compile(rule);
		executor.disableSecurity();
		return executor;
	}

	/**
	 * called if the given parallel gateway is completed
	 */
	private void handleCompletion(ProcessExecution processExecution, ParallelGateway parallelGateway) {
		createNextTokens(processExecution, parallelGateway, activeTokensIn(processExecution, parallelGateway));
	}

	/**
	 * Walks the given path to the new task or event pointed to.
	 *
	 * @throws TopLogicException
	 *         If the process could never continue there.
	 */
	public void execute(Token previousToken, List<Edge> path, Object additional) {
		ProcessExecution processExecution = previousToken.getProcessExecution();

		Edge lastEdge = path.get(path.size() - 1);
		Node target = lastEdge.getTarget();

		if (target instanceof Task
			|| target instanceof ParallelGateway
			|| target instanceof ExclusiveGateway
			|| target instanceof EndEvent
			|| target instanceof IntermediateThrowEvent
			|| target instanceof IntermediateCatchEvent
		) {
			ResKey problem = getTriggerProblem(processExecution, target);
			if (problem != null) {
				throw new TopLogicException(problem);
			}

			Token nextToken = move(processExecution, previousToken, target);

			// Execute default operation only if the last edge doesn't skip it
			SearchExpression defaultOperation = processExecution.getProcess().getParticipant().getDefaultOperation();
			if (defaultOperation != null &&
				!(lastEdge instanceof SequenceFlow flow && flow.getSkipStandardOperation())) {
				compileWithoutSecurity(defaultOperation).execute(processExecution, previousToken, nextToken,
					additional);
			}

			for (Edge edge : path) {
				if (edge instanceof SequenceFlow flow) {
					// Handle any edge-specific operations
					SearchExpression operation = flow.getOperation();
					if (operation != null) {
						compileWithoutSecurity(operation).execute(processExecution, previousToken, nextToken,
							additional);
					}
				}
			}

			update(processExecution);
		} else {
			throw new RuntimeException(
				"Cannot execute edge with target " + target + " on " + processExecution);
		}
	}



	/**
	 * Moves the process from the given {@link Token} to the given {@link Node}.
	 *
	 * <p>
	 * The process does not have to have an edge to the node. No automatic steps are executed, see
	 * {@link #update(ProcessExecution)}.
	 * </p>
	 *
	 * @param previousToken
	 *        The token to complete, <code>null</code> when the process starts at the node.
	 * @return The active token for the given node. The {@link BoundaryEvent}s attached to the node
	 *         have tokens of their own.
	 */
	public static Token move(ProcessExecution execution, Token previousToken, Node node) {
		Token result = arrive(execution, node, BPEUtil.asSet(previousToken));
		if (previousToken != null) {
			leave(execution, previousToken);
		}
		return result;
	}

	private void handleEndEvent(ProcessExecution processExecution) {
		// create token on end event to store the date the process execution stopped
		removeAllActiveTokens(processExecution);
		processExecution.setExecutionState(
			(TLClassifier) TLModelUtil.resolveQualifiedName("tl.bpe.execution:ExecutionState#FINISHED"));
	}

	private void removeAllActiveTokens(ProcessExecution processExecution) {
		processExecution.setActiveTokens(new HashSet<>());
	}

	/**
	 * a {@link ParallelGateway} is completed if it has as many active tokens showing to it as it
	 * has incoming edges
	 */
	private boolean checkForCompletion(ProcessExecution processExecution, ParallelGateway parallelGateway) {

		// get all tokens showing to the gateway
		Set<? extends Token> tokensPointingTo = activeTokensIn(processExecution, parallelGateway);

		int numberOfTokensNeededToComplete = parallelGateway.getIncomming().size();
		return tokensPointingTo.size() == numberOfTokensNeededToComplete;
	}

	/**
	 * Completes the given {@link Token}, because the process goes on from there.
	 *
	 * <p>
	 * An event at the boundary of a task cancels the task, if it is
	 * {@link BoundaryEvent#getCancelActivity() configured} to do so.
	 * </p>
	 */
	private static void leave(ProcessExecution processExecution, Token token) {
		List<Token> cancelled = token.getNode() instanceof BoundaryEvent event && event.getCancelActivity()
			? getTaskTokens(processExecution, token)
			: List.of();

		complete(processExecution, token);
		for (Token taskToken : cancelled) {
			complete(processExecution, taskToken);
		}
	}

	/**
	 * Completes the given {@link Token}, for a {@link Task} together with the tokens of the
	 * {@link BoundaryEvent}s of the same pass.
	 */
	private static void complete(ProcessExecution processExecution, Token token) {
		finish(processExecution, token);

		if (token.getNode() instanceof Task task) {
			Set<? extends Token> previous = token.getPrevious();
			if (getActiveTokens(processExecution, node -> node == task, previous).isEmpty()) {
				Set<? extends BoundaryEvent> events = boundaryEvents(task);
				for (Token boundaryToken : getActiveTokens(processExecution, events::contains, previous)) {
					finish(processExecution, boundaryToken);
				}
			}
		}
	}

	private static void finish(ProcessExecution processExecution, Token token) {
		token.setFinishDate(new Date());
		token.setFinishBy(TLContext.currentUser());

		// check if token is still active
		if (processExecution.getActiveTokens().contains(token)) {
			processExecution.removeActiveToken(token);
		}
	}

	private static void activate(ProcessExecution processExecution, Token token) {
		Node node = token.getNode();
		ResKey problem = getWaitProblem(processExecution, node);
		if (problem != null) {
			Logger.error("The process '" + processExecution + "' waits at the node '" + name(node) + "' for ever: "
				+ Resources.getLogInstance().getString(problem), ExecutionEngine.class);
		}
		processExecution.addActiveToken(token);
	}

	/**
	 * inits the new created {@link ProcessExecution}
	 * 
	 * Creates a token for the first {@link Task}, i.e. the task after the start event. If more than
	 * one start events exist, a context for the initialization of the {@link ProcessExecution} must
	 * be provided. This is not covered here.
	 */
	public void init(ProcessExecution execution, StartEvent startEvent) {
		// set token on start event
		move(execution, null, startEvent);

		// start also all timer events of the process of the start event
		Process process = startEvent.getProcess();
		for (StartEvent timerStartEvent : getTimerStartEvents(process)) {
			move(execution, null, timerStartEvent);
		}

		update(execution);
	}



	private List<StartEvent> getTimerStartEvents(Process process) {
		return getStartEvents(process)
			.filter(start -> start.getDefinition() instanceof TimerEventDefinition)
			.toList();
	}

	/**
	 * All start events that can be triggered manually in the given {@link Collaboration}.
	 */
	public List<StartEvent> getManualStartEvents(Collaboration collaboration) {
		return filterManual(
			collaboration.getProcesses().stream()
			.flatMap(ExecutionEngine::getStartEvents)
		).toList();
	}

	/**
	 * All active {@link Token}s of the given {@link ProcessExecution} in the given state..
	 */
	private static Set<Token> activeTokensIn(ProcessExecution processExecution, Node state) {
		return processExecution.getActiveTokens().stream().filter(t -> t.getNode() == state)
			.collect(Collectors.toSet());
	}

	/**
	 * The one and only outgoing {@link Edge} from the given {@link Node}, or <code>null</code> if
	 * there is none.
	 *
	 * @throws IllegalStateException
	 *         If there are multiple outgoing edges.
	 */
	public static Edge getSingleOutgoingEdge(Node node) {
		Set<? extends Edge> edges = node.getOutgoing();
		switch (edges.size()) {
			case 0:
				return null;
			case 1:
				return edges.iterator().next();
			default:
				throw new IllegalStateException(
					"Node " + node + " must only have a single outgoing edge, found: " + edges);
		}
	}

	/**
	 * Allocates an instance of the model type of the process being started at the given
	 * {@link StartEvent}.
	 *
	 * @see #getModelType(StartEvent)
	 */
	public static ProcessExecution createProcessModel(StartEvent startEvent) {
		return (ProcessExecution) ModelService.getInstance().getFactory().createObject(getModelType(startEvent));
	}

	/**
	 * The model type to allocate for a {@link ProcessExecution} started at the given
	 * {@link StartEvent}.
	 */
	public static TLClass getModelType(StartEvent startEvent) {
		TLClass modelType = startEvent.getProcess().getParticipant().getModelType();
		if (modelType == null) {
			modelType = TlBpeExecutionFactory.getProcessExecutionType();
		}
		return modelType;
	}

	/**
	 * The given stream filtered for {@link StartEvent}s that can be triggered manually.
	 */
	public static Stream<StartEvent> filterManual(Stream<StartEvent> startEvents) {
		return startEvents.filter(start -> start.getDefinition() == null);
	}

	private static Stream<StartEvent> getStartEvents(Process process) {
		return filterStartEvents(process.getNodes().stream());
	}

	/**
	 * The given stream filtered for {@link StartEvent}s.
	 */
	public static Stream<StartEvent> filterStartEvents(Stream<? extends Node> nodes) {
		return nodes
			.filter(n -> n instanceof StartEvent)
			.map(n -> ((StartEvent) n));
	}

	/**
	 * {@link TypedRuntimeModule} of the {@link ExecutionEngine}.
	 */
	public static final class Module extends TypedRuntimeModule<ExecutionEngine> {

		/**
		 * Singleton {@link ExecutionEngine.Module} instance.
		 */
		public static final ExecutionEngine.Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<ExecutionEngine> getImplementation() {
			return ExecutionEngine.class;
		}

	}

}
