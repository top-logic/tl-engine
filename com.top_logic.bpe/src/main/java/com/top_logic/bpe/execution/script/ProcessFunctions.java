/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.execution.script;

import static com.top_logic.bpe.execution.engine.I18NConstants.ERROR_FORCE_TRANSITION_NOT_ALLOWED__EXECUTION;

import java.util.Collections;
import java.util.List;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.bpe.BPEUtil;
import com.top_logic.bpe.bpml.model.BoundaryEvent;
import com.top_logic.bpe.bpml.model.Edge;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.bpml.model.StartEvent;
import com.top_logic.bpe.bpml.model.Task;
import com.top_logic.bpe.execution.engine.ExecutionEngine;
import com.top_logic.bpe.execution.engine.ProcessExecutions;
import com.top_logic.bpe.execution.model.ProcessExecution;
import com.top_logic.bpe.execution.model.Token;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.I18NConstants;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.operations.Effect;
import com.top_logic.model.search.expr.config.operations.ResultType;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.Unfiltered;
import com.top_logic.model.search.expr.config.operations.UsesSecurity;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * TL-Script functions executing processes.
 *
 * @see BPEFunctions
 */
@ScriptPrefix("")
public class ProcessFunctions extends TLScriptFunctions {

	private static final String DEFAULT_PROCESS_NAME = "newProcessInstance";

	/**
	 * Creates and initializes a new process instance based on a start event. The function
	 * initializes a new process instance with the provided <code>StartEvent</code> and sets its
	 * name. The process instance can be initialized with either a given name or will use a default
	 * name if none is provided.
	 *
	 * <p>
	 * With security (e.g. in a view, a REST service or an AI agent), the current user must be
	 * allowed to create objects of the process type of the start event. Otherwise the function fails
	 * with an error message.
	 * </p>
	 *
	 * <pre>// Creates a process instance for the given StartEvent
	 * createProcessInstance($startEvent)
	 *
	 * // Creates a process instance for the given StartEvent with a specific name
	 * createProcessInstance($startEvent, "Ticket-001")</pre>
	 *
	 * @param startEvent
	 *        The start event object used to initialize the process.
	 * @param name
	 *        Name for the new process instance. An empty name is replaced by the default. Default:
	 *        "newProcessInstance".
	 * @return Returns the created and initialized process instance. If no start event is given, null is
	 *         returned.
	 */
	@Label("Create process instance")
	@Unfiltered
	@ResultType(TypeSpec.OBJECT_TYPE)
	public static ProcessExecution createProcessInstance(@Mandatory StartEvent startEvent, String name,
			@UsesSecurity boolean withSecurity) {
		if (startEvent == null) {
			return null;
		}
		TLClass modelType = ExecutionEngine.getModelType(startEvent);
		if (withSecurity
			&& !ModelAccessRights.getInstance().isAllowedCreate(TLContext.currentUser(), modelType, (TLObject) null)) {
			throw new TopLogicException(I18NConstants.CREATE_PERMISSION_DENIED__TYPE.fill(modelType));
		}
		ProcessExecution processExecution =
			(ProcessExecution) ModelService.getInstance().getFactory().createObject(modelType);
		processExecution.tSetData("name", StringServices.isEmpty(name) ? DEFAULT_PROCESS_NAME : name);
		ProcessExecutions.initialize(processExecution, startEvent);
		return processExecution;
	}

	/**
	 * Executes a transition from the current token to a specified target node in a process instance
	 * if there is a valid path between them.
	 *
	 * <p>
	 * With security (e.g. in a view, a REST service or an AI agent), the current user must be
	 * allowed to complete the task of the token, as in the user interface: the token must still be
	 * active, and the user must be an actor of its task (or the one who started the process, for its
	 * first task). Otherwise the function fails with an error message.
	 * </p>
	 *
	 * <pre>// Create a process instance with specific name
	 * processInstance = createProcessInstance($startEvent, "Process-001");
	 *
	 * // Get one of the current Tokens
	 * currentToken = $processInstance.get(`tl.bpe.execution:ProcessExecution#activeTokens`).firstElement();
	 *
	 * // Get all reachable nodes from current token
	 * targetNode = reachableNodes($currentToken).firstElement();
	 *
	 * // Execute Transition to first element of reachableNodes
	 * executeTransition($currentToken, $targetNode)</pre>
	 *
	 * <p>
	 * <b>Output: </b>true - The active Token of "Process-001" is now the token associated with
	 * <code>$targetNode</code>.
	 * </p>
	 *
	 * @param currentToken
	 *        Current token of a process instance
	 * @param target
	 *        Target node of the transition
	 * @return Returns true if the transition was executed successfully, false if the transition is not
	 *         possible or the parameters are invalid.
	 */
	@Label("Execute transition")
	public static boolean executeTransition(@Mandatory Token currentToken, @Mandatory Node target,
			@UsesSecurity boolean withSecurity) {
		if (currentToken == null || target == null) {
			return false;
		}
		if (withSecurity && !ThreadContext.isSecurityBypassed()) {
			ProcessExecutions.checkMayFinish(TLContext.currentUser(), currentToken);
		}
		List<Edge> path = BPEUtil.getPossibleTransitions(currentToken).getOrDefault(target, Collections.emptyList());
		if (path.isEmpty()) {
			return false;
		}
		ExecutionEngine.getInstance().execute(currentToken, path, null);
		return true;
	}

	/**
	 * Returns all nodes that can be reached from the current token of a process instance.
	 *
	 * <pre>// Create a process instance with specific name
	 * processInstance = createProcessInstance($startEvent, "Process-001");
	 *
	 * // Get one of the current Tokens
	 * currentToken = $processInstance.get(`tl.bpe.execution:ProcessExecution#activeTokens`).firstElement();
	 *
	 * // Get all reachable nodes from current token
	 * reachableNodes($currentToken)</pre>
	 *
	 * <p>
	 * <b>Output: </b> A set of reachable Nodes: [Node 2, Node 3, ...]
	 * </p>
	 *
	 * @param currentToken
	 *        Current token of a process instance
	 * @return Returns a set of reachable nodes that the current user is allowed to see. Returns false if no
	 *         token is given. Type: Set&lt;Node&gt;.
	 */
	@Label("Reachable Nodes")
	@SideEffectFree
	@Unfiltered
	@ResultType(TypeSpec.OBJECT_TYPE)
	public static Object reachableNodes(@Mandatory Token currentToken, @UsesSecurity boolean withSecurity) {
		return currentToken == null ? false
			: SearchExpression.discoverable(BPEUtil.getPossibleTransitions(currentToken).keySet(), withSecurity);
	}

	/**
	 * Forces a process instance to transition to a specific task. This method allows direct
	 * manipulation of the workflow state by bypassing normal flow controls. It should be used with
	 * caution.
	 *
	 * <p>
	 * With security (e.g. in a view, a REST service or an AI agent), only an administrator may force
	 * a transition. For any other user, the function fails with an error message.
	 * </p>
	 *
	 * <pre>//lets say we have a process with 4 Tasks: Submitted, InProgress, Review, Closed
	 * //The normal flow would be:
	 * // Submitted -&gt; InProgress -&gt; Review -&gt; Closed
	 * //But sometimes we need to skip steps and force a processInstance directly to Closed
	 * //This example shows how to move a process from Submitted directly to Closed,
	 * //bypassing both InProgress and Review tasks.
	 * //Here's how we can do this:
	 *
	 * // First create a process instance with a specific name
	 * processInstance = createProcessInstance($startEvent, "Process-001");
	 *
	 * // Find the Closed task in our workflow definition
	 * closedTask = all(`tl.bpe.bpml:Participant`)
	 *     // Find the matching participant (workflow)
	 *     .filter(p -&gt; $p.get(`tl.bpe.bpml:Participant#name`) == "MyWorkflow")
	 *     // Get the single matching participant
	 *     .singleElement()
	 *     // Get its process
	 *     .get(`tl.bpe.bpml:Participant#process`)
	 *     // Get all nodes
	 *     .get(`tl.bpe.bpml:Process#nodes`)
	 *     // Filter out the Closed task
	 *     .filter(n -&gt; $n.get(`tl.bpe.bpml:Node#name`) == "Closed")
	 *     .singleElement();
	 *
	 * // Force the process to move directly to the Closed task, skipping InProgress and Review
	 * forceTransition($processInstance, $closedTask)</pre>
	 *
	 * @param processInstance
	 *        The process instance whose state should be modified.
	 * @param node
	 *        The target task where the new token should be created. The timers at the boundary of the task
	 *        start as well.
	 * @return Returns <code>true</code> if the token transition was successful. Returns <code>false</code>
	 *         if an argument is missing.
	 */
	@Label("Force Transition")
	@Effect(SideEffect.DATABASE)
	public static boolean forceTransition(@Mandatory ProcessExecution processInstance, @Mandatory Task node,
			@UsesSecurity boolean withSecurity) {
		if (processInstance == null || node == null) {
			return false;
		}
		if (withSecurity && !ThreadContext.isAdmin()) {
			throw new TopLogicException(ERROR_FORCE_TRANSITION_NOT_ALLOWED__EXECUTION.fill(processInstance));
		}
		Token currentToken = processInstance.getActiveTokens().stream()
			.filter(token -> !(token.getNode() instanceof BoundaryEvent))
			.findFirst().orElseThrow();
		ExecutionEngine.move(processInstance, currentToken, node);
		return true;
	}

}
