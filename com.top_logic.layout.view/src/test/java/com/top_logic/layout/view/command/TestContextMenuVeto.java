/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.react.control.TextPart;
import test.com.top_logic.layout.view.command.FakeCommandModelBase;
import test.com.top_logic.layout.view.model.DeletableItem;

import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.overlay.ContextMenuContribution;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener;
import com.top_logic.layout.react.control.overlay.ContextMenuOpener.MenuRenderer;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.react.control.upload.FileRequest;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * Tests a context menu whose target channels a form with unsaved input depends on: the menu opens
 * for the element it was requested on once the user has given the input up, and not at all
 * otherwise.
 */
public class TestContextMenuVeto extends TestCase {

	private static final ContextMenuTarget FIRST = new ContextMenuTarget("first", "first selection");

	private static final ContextMenuTarget SECOND = new ContextMenuTarget("second", "second selection");

	private VetoFixture _window;

	private ContextMenuChannels _channels;

	private ViewChannel _target;

	private ViewChannel _clicked;

	private Renderer _renderer;

	private MenuRegionControl _region;

	/** The files processed, with the target of the menu then. */
	private List<String> _uploaded;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_window = new VetoFixture();
		_channels = new ContextMenuChannels("target", "clicked");
		_target = _channels.channels().get(0);
		_clicked = _channels.channels().get(1);
		_renderer = new Renderer();
		_uploaded = new ArrayList<>();
		_region = new MenuRegionControl(_window.context, new ReactStackControl(_window.context, List.of()),
			List.of(new ContextMenuContribution(target -> {
				// The region publishes the target.
			}, List.of(new UploadCommand()))), new ContextMenuOpener(_renderer), MenuTrigger.CONTEXT_MENU, null,
			_channels, false);
		_region.attach();
	}

	/** While the question is open and after "Cancel", no menu is open and the channels are unchanged. */
	public void testCancel() {
		openedOnFirst();
		_window.dependOn(_target);

		open(SECOND);
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		assertNotOpened();

		_window.dialogs.cancel();
		assertNotOpened();
	}

	/** After "Discard", the menu opens for the element it was requested on, where it was requested. */
	public void testDiscard() {
		openedOnFirst();
		_window.dependOn(_target);

		open(SECOND);
		_window.dialogs.discard();

		assertTrue(_renderer._open);
		assertEquals("at 1, 2", _renderer._place);
		assertPublished(SECOND);
		assertEquals(1, _window.dialogs.opened());
	}

	/** After "Cancel", the next menu does not open for the target given up. */
	public void testTargetCountsOnce() {
		_window.dependOn(_target);
		open(SECOND);
		_window.dialogs.cancel();
		_window.form.executeDiscard();

		open(null);

		assertTrue(_renderer._open);
		assertPublished(ContextMenuTarget.only(null));
	}

	/** Where only the second channel asks, the first one has its former value until the answer. */
	public void testSecondChannelAsks() {
		openedOnFirst();
		_window.dependOn(_clicked);

		open(SECOND);
		assertNotOpened();
		_window.dialogs.cancel();
		assertNotOpened();

		open(SECOND);
		_window.dialogs.discard();
		assertTrue(_renderer._open);
		assertPublished(SECOND);
	}

	/** A menu of a region that is gone by the time of the answer does not open. */
	public void testRegionGoneMeanwhile() {
		openedOnFirst();
		_window.dependOn(_target);
		open(SECOND);
		_region.cleanupTree();

		_window.dialogs.discard();

		assertNotOpened();
	}

	/** The menu does not open for an object that is deleted by the time of the answer. */
	public void testTargetDeletedMeanwhile() {
		DeletableItem item = new DeletableItem("item");
		assertRefusedAsDeleted(item, ContextMenuTarget.only(item));
	}

	/** The menu does not open for a selection of which nothing is left, either. */
	public void testSelectionDeletedMeanwhile() {
		DeletableItem item = new DeletableItem("item");
		assertRefusedAsDeleted(item, new ContextMenuTarget("clicked", Set.of(item)));
	}

	/** The menu opens for the rest of a selection some objects of which are deleted. */
	public void testPartOfSelectionDeletedMeanwhile() {
		_window.dependOn(_target);
		DeletableItem deleted = new DeletableItem("deleted");
		DeletableItem kept = new DeletableItem("kept");
		open(new ContextMenuTarget(kept, Set.of(kept, deleted)));
		deleted.markDeleted();

		_window.dialogs.discard();

		assertTrue(_renderer._open);
		assertEquals(Set.of(kept), DeletedObjects.withoutDeleted(_target.get()));
	}

	/** Files chosen for an entry are not processed for an object that is deleted when they arrive. */
	public void testUploadForDeletedTarget() {
		openedOnFirst();
		DeletableItem item = new DeletableItem("item");
		FileRequest request = chooseEntry(ContextMenuTarget.only(item));
		open(SECOND);
		item.markDeleted();

		assertEquals(com.top_logic.layout.react.I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE,
			CommandFailures.failure("The object is deleted.", () -> upload(request)).getErrorKey());
		assertEquals(List.of(), _uploaded);
		assertPublished(SECOND);
	}

	private void assertRefusedAsDeleted(DeletableItem item, ContextMenuTarget target) {
		openedOnFirst();
		_window.dependOn(_target);
		open(target);
		item.markDeleted();

		assertEquals(com.top_logic.layout.react.I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE,
			CommandFailures.failure("The object is deleted.", () -> _window.dialogs.discard()).getErrorKey());
		assertNotOpened();
	}

	/**
	 * Files chosen for an entry are processed for its target after "Discard", if publishing it again
	 * asks, and not at all after "Cancel".
	 */
	public void testUploadAsks() {
		openedOnFirst();
		FileRequest cancelled = chooseEntry();
		FileRequest discarded = chooseEntry(FIRST);
		open(SECOND);
		_window.dependOn(_target);

		upload(cancelled);
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		_window.dialogs.cancel();
		assertEquals(List.of(), _uploaded);
		assertPublished(SECOND);

		upload(discarded);
		assertEquals(List.of(), _uploaded);
		assertPublished(SECOND);
		_window.dialogs.discard();
		assertEquals(List.of("one.txt for first selection"), _uploaded);
		assertPublished(SECOND);
	}

	private void openedOnFirst() {
		open(FIRST);
		assertPublished(FIRST);
		_renderer._open = false;
	}

	private void open(ContextMenuTarget target) {
		if (target != null) {
			_channels.openingOn(target);
		}
		_region.executeCommand(MenuRegionControl.CMD_OPEN_MENU,
			Map.of(MenuRegionControl.ARG_X, 1, MenuRegionControl.ARG_Y, 2));
	}

	private FileRequest chooseEntry(ContextMenuTarget target) {
		open(target);
		return chooseEntry();
	}

	/** Chooses the only entry of the menu, as a client command does. */
	private FileRequest chooseEntry() {
		try (FileRequest.Collector collector = new FileRequest.Collector()) {
			_renderer._select.accept(_renderer._items.get(0).id());
			assertNotNull("The command asks for files.", collector.getRequest());
			return collector.getRequest();
		}
	}

	private static void upload(FileRequest request) {
		UploadSupport.handleUpload(request, new DummyDisplayContext(),
			List.of(new TextPart(UploadSupport.FILE_PART, "one.txt", "content")));
	}

	private void assertNotOpened() {
		assertFalse("No menu is open.", _renderer._open);
		assertPublished(FIRST);
	}

	private void assertPublished(ContextMenuTarget expected) {
		assertEquals(expected.target(), _target.get());
		assertEquals(expected.clicked(), _clicked.get());
	}

	/** A command asking for files. */
	private final class UploadCommand extends FakeCommandModelBase {

		UploadCommand() {
			super("upload");
		}

		@Override
		public void perform(ReactContext context) {
			FileRequest.open(_window.context, FileChooserDisplay.of("*", false), (files, onSettled) -> {
				_uploaded.add(files.get(0).getName() + " for " + _target.get());
				onSettled.run();
			});
		}
	}

	/** Remembers the menu shown last. */
	private static final class Renderer implements MenuRenderer {

		List<MenuEntry> _items = List.of();

		Consumer<String> _select;

		String _place;

		boolean _open;

		@Override
		public void show(int x, int y, List<MenuEntry> items, Consumer<String> selectHandler,
				Runnable closeHandler) {
			_items = items;
			_select = selectHandler;
			_place = "at " + x + ", " + y;
			_open = true;
		}

		@Override
		public void hide() {
			_open = false;
		}
	}

	/**
	 * Suite requiring the texts of the question and the types of uploaded files.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(ServiceTestSetup.createSetup(TestContextMenuVeto.class,
			TypeIndex.Module.INSTANCE, ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
			MimeTypesModule.Module.INSTANCE));
	}

}
