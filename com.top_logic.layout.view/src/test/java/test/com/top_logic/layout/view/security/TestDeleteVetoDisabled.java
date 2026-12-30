/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import junit.framework.Test;

import test.com.top_logic.layout.view.model.CommittedModelChanges;
import test.com.top_logic.layout.view.model.CommittedModelChanges.ScopedReactContext;

import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.DeleteObjectAction;
import com.top_logic.layout.view.command.DeleteVetoDisabled;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.model.access.DeleteConstraint;
import com.top_logic.model.annotate.persistency.TLDeleteConstraints;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that {@link DeleteVetoDisabled} disables a command for an object whose deletion the
 * {@link TLDeleteConstraints} of the model forbid, and follows each change the constraints depend on.
 *
 * <p>
 * A document of the test model cannot be deleted while it is locked, or while a citation names it. A
 * citation holds only the name of the document, so its change is no change of the document.
 * </p>
 */
public class TestDeleteVetoDisabled extends AbstractModelAccessTest {

	static final String TEST_MODULE = "TestViewDeleteConstraints:";

	static final String DOCUMENT = TEST_MODULE + "Document";

	static final String CITATION = TEST_MODULE + "Citation";

	static final String FOLDER = TEST_MODULE + "Folder";

	static final String DOCUMENTS = "documents";

	static final String BROKEN = TEST_MODULE + "Broken";

	static final String LOCKED = "locked";

	static final String CITED_DOCUMENT = "documentName";

	/** The message of the constraint for a {@link #LOCKED} document. */
	static final String LOCKED_REASON = "test.deleteConstraint.locked";

	private static final String CHANNEL = "document";

	private final DeleteVetoDisabled _rule = new DeleteVetoDisabled();

	private TLObject _document;

	private TLObject _lockedDocument;

	/** The citations forbidding the deletion of their document. */
	private final List<TLObject> _citations = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_document = newObject(DOCUMENT, "document");
		_lockedDocument = newObject(DOCUMENT, "lockedDocument");
		update(_lockedDocument, LOCKED, true);
	}

	@Override
	protected void tearDown() throws Exception {
		if (_lockedDocument.tValid()) {
			update(_lockedDocument, LOCKED, false);
		}
		for (TLObject citation : _citations) {
			if (citation.tValid()) {
				update(citation, CITED_DOCUMENT, null);
			}
		}
		super.tearDown();
	}

	/**
	 * The message of the constraint is the reason of the disabled command.
	 */
	public void testConstraint() {
		assertSame(ExecutableState.EXECUTABLE, _rule.isExecutable(_document));
		assertDisabled(LOCKED_REASON, _rule.isExecutable(_lockedDocument));
		assertSame("Nothing to check.", ExecutableState.EXECUTABLE, _rule.isExecutable(null));
	}

	/**
	 * An object already deleted, e.g. in another window, is nothing to check.
	 */
	public void testDeletedObject() {
		TLObject deleted = newObject(DOCUMENT, "deleted");
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			deleted.tDelete();
			tx.commit();
		}
		assertSame(ExecutableState.EXECUTABLE, _rule.isExecutable(deleted));
	}

	/**
	 * One object that must not be deleted disables a command deleting several ones. The reason names
	 * it.
	 */
	public void testMultipleObjects() {
		becomeUser(_root);
		TLObject other = newObject(DOCUMENT, "other");
		assertSame(ExecutableState.EXECUTABLE, _rule.isExecutable(List.of(_document, other)));
		assertDisabled(LOCKED_REASON, _rule.isExecutable(List.of(_lockedDocument)));

		ExecutableState refused = _rule.isExecutable(List.of(_document, _lockedDocument, other));
		assertTrue("Got: " + refused, refused.isDisabled());
		Resources resources = Resources.getInstance();
		assertEquals("lockedDocument: " + resources.getString(ResKey.internalCreate(LOCKED_REASON)),
			resources.getString(refused.getI18NReasonKey()));
	}

	/**
	 * The object edited in a form is checked with its stored values, which are those a deletion finds.
	 */
	public void testEditedObject() {
		TLObjectOverlay overlay = new TLObjectOverlay(_lockedDocument);
		overlay.tUpdateByName(LOCKED, false);
		assertDisabled(LOCKED_REASON, _rule.isExecutable(overlay));
	}

	/**
	 * A constraint that fails disables the command instead of failing the display.
	 */
	public void testProbeConstraint() {
		TLObject broken = newObject(BROKEN, "broken");
		ProbeConstraint._fails = true;
		try {
			assertDisabled(com.top_logic.tool.execution.I18NConstants.ERROR_DELETE_CHECK_FAILED.getKey(),
				_rule.isExecutable(broken));
		} finally {
			ProbeConstraint._fails = false;
		}
		assertSame(ExecutableState.EXECUTABLE, _rule.isExecutable(broken));
	}

	/**
	 * The constraint considers objects the user may not see. The reason displayed is the one the
	 * commit reports.
	 */
	public void testReasonIsThatOfTheCommit() {
		newCitation("document");

		for (Person user : List.of(_root, _roleless)) {
			becomeUser(user);
			ExecutableState state = _rule.isExecutable(_document);
			assertTrue("Got: " + state, state.isDisabled());
			assertEquals(refusedDeletion(_document), state.getI18NReasonKey());
		}
	}

	/**
	 * A deletion refused because of a part deleted together with its container names the part, as far
	 * as the user may discover it.
	 */
	public void testRefusedPart() {
		TLObject folder = newObject(FOLDER, "folder");
		update(folder, DOCUMENTS, List.of(_document, _lockedDocument));
		assertSame("Parts are checked at the commit only.", ExecutableState.EXECUTABLE, _rule.isExecutable(folder));

		becomeUser(_root);
		assertRefusedPart(_lockedDocument, refusedDeletion(folder));
		Resources resources = Resources.getInstance();
		assertEquals("lockedDocument: " + resources.getString(ResKey.internalCreate(LOCKED_REASON)),
			resources.getString(refusedDeletion(folder)));
		assertEquals("A single object is not named, also if it is stored in a reference.", LOCKED_REASON,
			refusedDeletion(_lockedDocument).getKey());

		becomeUser(_roleless);
		assertRefusedPart(com.top_logic.model.annotate.util.I18NConstants.MASKED_OBJECT, refusedDeletion(folder));
		ThreadContext.withoutSecurityChecks(() -> {
			assertRefusedPart(com.top_logic.model.annotate.util.I18NConstants.MASKED_OBJECT, refusedDeletion(folder));
			return null;
		});
		assertEquals("The disabled command does not name it either.",
			com.top_logic.model.annotate.util.I18NConstants.MASKED_OBJECT,
			_rule.isExecutable(List.of(_document, _lockedDocument)).getI18NReasonKey().arguments()[0]);
	}

	private static void assertRefusedPart(Object expectedName, ResKey reason) {
		assertEquals("Got: " + reason, 2, reason.arguments().length);
		assertEquals(expectedName, reason.arguments()[0]);
		assertEquals(LOCKED_REASON, ((ResKey) reason.arguments()[1]).getKey());
	}

	/**
	 * The button of a command deleting an object follows the object, and objects only its constraint
	 * reads.
	 */
	public void testDeleteCommandFollowsChanges() {
		GenericViewCommand.Config config = TypedConfiguration.newConfigItem(GenericViewCommand.Config.class);
		config.getActions().add(TypedConfiguration.newConfigItem(DeleteObjectAction.Config.class));
		checkFollowsChanges(config);
	}

	/**
	 * The button of a command with the configured rule follows the same changes.
	 */
	public void testConfiguredRuleFollowsChanges() {
		GenericViewCommand.Config config = TypedConfiguration.newConfigItem(GenericViewCommand.Config.class);
		config.getExecutability().add(TypedConfiguration.newConfigItem(DeleteVetoDisabled.Config.class));
		checkFollowsChanges(config);
	}

	private void checkFollowsChanges(GenericViewCommand.Config config) {
		becomeUser(_root);
		config.getInputs().add(new InputRef(new ChannelRef(CHANNEL)));
		GlobalModelEventForwarder scope = CommittedModelChanges.modelScope();
		ViewContext context = new DefaultViewContext(new ScopedReactContext(scope));
		ViewChannel channel = new DefaultViewChannel(CHANNEL);
		context.registerChannel(CHANNEL, channel);
		channel.set(_document);

		GenericViewCommand command =
			(GenericViewCommand) new DefaultInstantiationContext(TestDeleteVetoDisabled.class).getInstance(config);
		ViewCommandModel model = ViewCommandModel.forCommand(context, command, config);
		model.attach(scope);
		assertTrue("Got: " + model.getExecutableState(), model.isExecutable());

		update(_document, LOCKED, true);
		scope.synthesizeModelEvents();
		assertDisabled(LOCKED_REASON, model.getExecutableState());

		update(_document, LOCKED, false);
		scope.synthesizeModelEvents();
		assertTrue("The constraint does not hold any more.", model.isExecutable());

		TLObject citation = newCitation("document");
		scope.synthesizeModelEvents();
		assertFalse("A citation was created.", model.isExecutable());

		update(citation, CITED_DOCUMENT, "lockedDocument");
		scope.synthesizeModelEvents();
		assertTrue("The citation names another document.", model.isExecutable());

		update(citation, CITED_DOCUMENT, "document");
		scope.synthesizeModelEvents();
		assertFalse(model.isExecutable());

		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			citation.tDelete();
			tx.commit();
		}
		scope.synthesizeModelEvents();
		assertTrue("The citation was deleted.", model.isExecutable());

		model.detach();
		newCitation("document");
		scope.synthesizeModelEvents();
		assertTrue("A command that is not displayed observes nothing.", model.isExecutable());
	}

	private TLObject newCitation(String documentName) {
		TLObject result = newObject(CITATION, "citation");
		_citations.add(result);
		update(result, CITED_DOCUMENT, documentName);
		return result;
	}

	static void update(TLObject object, String attribute, Object value) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tUpdateByName(attribute, value);
			tx.commit();
		}
	}

	private static ResKey refusedDeletion(TLObject object) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tDelete();
			tx.commit();
		} catch (TopLogicException ex) {
			return ex.getErrorKey();
		}
		throw new AssertionError("Expected the deletion to be refused.");
	}

	private static void assertDisabled(String expectedReason, ExecutableState state) {
		assertTrue("Expected a disabled command, got: " + state, state.isDisabled());
		assertEquals(expectedReason, state.getI18NReasonKey().getKey());
	}

	/**
	 * {@link DeleteConstraint} that can be made to fail, and records the objects it is asked about.
	 */
	public static class ProbeConstraint implements DeleteConstraint {

		static boolean _fails;

		static final List<TLObject> CHECKED = new ArrayList<>();

		@Override
		public Optional<ResKey> getDeleteVeto(TLObject obj) {
			CHECKED.add(obj);
			if (_fails) {
				throw new IllegalStateException("Failing constraint.");
			}
			return Optional.empty();
		}
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suite(TestDeleteVetoDisabled.class);
	}

}
