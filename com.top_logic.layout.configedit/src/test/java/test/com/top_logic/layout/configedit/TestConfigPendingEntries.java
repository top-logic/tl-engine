/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.configedit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.Positive;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.configedit.ConfigCollectionValue;
import com.top_logic.layout.configedit.ConfigFieldIndex;
import com.top_logic.layout.configedit.ConfigFieldModel;
import com.top_logic.layout.configedit.ConfigPendingEntries;
import com.top_logic.layout.configedit.ConfigPendingEntries.PendingEntry;
import com.top_logic.layout.configedit.ConfigValidation;
import com.top_logic.layout.configedit.ConfigValidation.Refusal;
import com.top_logic.layout.configedit.I18NConstants;

/**
 * Tests for {@link ConfigPendingEntries} - the entries the editor has created but the edited
 * collection cannot hold yet.
 *
 * <p>
 * Nothing here renders anything: the key field each entry reports its refusals at is built directly
 * as a {@link ConfigFieldModel}, the way the control would hand it over.
 * </p>
 */
public class TestConfigPendingEntries extends TestCase {

	/** An element of the edited collection, whose key is mandatory. */
	public interface Item extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		@Name(NAME)
		@Mandatory
		String getName();

		/** @see #getName() */
		void setName(String value);
	}

	/** A keyed collection, the only kind that has pending entries at all. */
	public interface KeyedConfig extends ConfigurationItem {

		/** Property name for {@link #getItems()}. */
		String ITEMS = "items";

		@Name(ITEMS)
		@Key(Item.NAME)
		List<Item> getItems();
	}

	/** An element of {@link OptionallyKeyedConfig}, whose key is optional. */
	public interface OptionalItem extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		@Name(NAME)
		String getName();

		/** @see #getName() */
		void setName(String value);
	}

	/** A keyed list that accepts anonymous entries. */
	public interface OptionallyKeyedConfig extends ConfigurationItem {

		/** Property name for {@link #getItems()}. */
		String ITEMS = "items";

		@Name(ITEMS)
		@Key(OptionalItem.NAME)
		List<OptionalItem> getItems();
	}

	/** An entry of {@link GroupsConfig} holding a keyed collection of its own. */
	public interface Group extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		/** Property name for {@link #getMembers()}. */
		String MEMBERS = "members";

		@Name(NAME)
		@Mandatory
		String getName();

		/** @see #getName() */
		void setName(String value);

		@Name(MEMBERS)
		@Key(Item.NAME)
		List<Item> getMembers();
	}

	/** A keyed collection whose entries hold keyed collections. */
	public interface GroupsConfig extends ConfigurationItem {

		/** Property name for {@link #getGroups()}. */
		String GROUPS = "groups";

		@Name(GROUPS)
		@Key(Group.NAME)
		List<Group> getGroups();
	}

	/** An item holding a keyed collection, and no {@link com.top_logic.basic.config.container.ConfigPart}. */
	public interface Section extends ConfigurationItem {

		/** Property name for {@link #getItems()}. */
		String ITEMS = "items";

		@Name(ITEMS)
		@Key(Item.NAME)
		List<Item> getItems();
	}

	/** An entry of {@link SectionedGroupsConfig} holding its sections. */
	public interface SectionedGroup extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		/** Property name for {@link #getSections()}. */
		String SECTIONS = "sections";

		@Name(NAME)
		@Mandatory
		String getName();

		/** @see #getName() */
		void setName(String value);

		@Name(SECTIONS)
		List<Section> getSections();
	}

	/** A keyed collection whose entries hold entries holding keyed collections. */
	public interface SectionedGroupsConfig extends ConfigurationItem {

		/** Property name for {@link #getGroups()}. */
		String GROUPS = "groups";

		@Name(GROUPS)
		@Key(SectionedGroup.NAME)
		List<SectionedGroup> getGroups();
	}

	/** An entry with a mandatory value besides its key, and a constrained one. */
	public interface CheckedItem extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		/** Property name for {@link #getLabel()}. */
		String LABEL = "label";

		/** Property name for {@link #getCount()}. */
		String COUNT = "count";

		@Name(NAME)
		@Mandatory
		String getName();

		/** @see #getName() */
		void setName(String value);

		@Name(LABEL)
		@Mandatory
		String getLabel();

		/** @see #getLabel() */
		void setLabel(String value);

		@Name(COUNT)
		@IntDefault(1)
		@Constraint(Positive.class)
		int getCount();

		/** @see #getCount() */
		void setCount(int value);
	}

	/** A keyed collection of {@link CheckedItem}s. */
	public interface CheckedConfig extends ConfigurationItem {

		/** Property name for {@link #getItems()}. */
		String ITEMS = "items";

		@Name(ITEMS)
		@Key(CheckedItem.NAME)
		List<CheckedItem> getItems();
	}

	/** An entry of {@link CheckedGroupsConfig} holding a keyed collection of {@link CheckedItem}s. */
	public interface CheckedGroup extends ConfigurationItem {

		/** Property name for {@link #getName()}. */
		String NAME = "name";

		/** Property name for {@link #getItems()}. */
		String ITEMS = "items";

		@Name(NAME)
		@Mandatory
		String getName();

		/** @see #getName() */
		void setName(String value);

		@Name(ITEMS)
		@Key(CheckedItem.NAME)
		List<CheckedItem> getItems();
	}

	/** A keyed collection of {@link CheckedGroup}s. */
	public interface CheckedGroupsConfig extends ConfigurationItem {

		/** Property name for {@link #getGroups()}. */
		String GROUPS = "groups";

		@Name(GROUPS)
		@Key(CheckedGroup.NAME)
		List<CheckedGroup> getGroups();
	}

	private KeyedConfig _config;

	private ConfigCollectionValue _value;

	private ConfigPendingEntries _pending;

	/** The items the re-render callback was asked to expand, in call order. */
	private List<ConfigurationItem> _rendered;

	/** The key field model most recently handed to each entry, as a render cycle would. */
	private Map<PendingEntry, ConfigFieldModel> _keyFields;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_config = TypedConfiguration.newConfigItem(KeyedConfig.class);
		_value = new ConfigCollectionValue(_config, _config.descriptor().getProperty(KeyedConfig.ITEMS));
		_rendered = new ArrayList<>();
		_keyFields = new HashMap<>();
		_pending = new ConfigPendingEntries(_value, new ConfigFieldIndex(), _rendered::add);
	}

	/** Starts a pending entry and gives it the key field the control would build for it. */
	private PendingEntry start() {
		PendingEntry pending = _pending.start(TypedConfiguration.newConfigItem(Item.class));
		return withKeyField(pending);
	}

	/**
	 * Hands the entry the key field model, as a render cycle does, and remembers it so a test can
	 * read back what a refused confirmation reported there.
	 */
	private PendingEntry withKeyField(PendingEntry pending) {
		ConfigurationItem entry = pending.entry();
		ConfigFieldModel keyField = new ConfigFieldModel(entry, _value.keyProperty(entry));
		pending.setKeyFieldModel(keyField);
		_keyFields.put(pending, keyField);
		return pending;
	}

	private static void name(PendingEntry pending, String key) {
		((Item) pending.entry()).setName(key);
	}

	private List<String> committedNames() {
		List<String> result = new ArrayList<>();
		for (Item item : _config.getItems()) {
			result.add(item.getName());
		}
		return result;
	}

	/** A started entry is held here, not in the collection. */
	public void testAStartedEntryIsNotInTheCollection() {
		start();

		assertEquals(1, _pending.entries().size());
		assertEquals(0, _config.getItems().size());
	}

	/** Several entries may be pending at once - none of them has claimed anything. */
	public void testSeveralEntriesMayBePendingAtOnce() {
		start();
		start();

		assertEquals(2, _pending.entries().size());
		assertEquals(0, _config.getItems().size());
	}

	/** Confirming a named entry moves it into the collection. */
	public void testConfirmingANamedEntryCommitsIt() {
		PendingEntry pending = start();
		name(pending, "first");

		_pending.confirm(pending);

		assertEquals(Arrays.asList("first"), committedNames());
		assertEquals("The entry is no longer pending once it is in the collection.",
			0, _pending.entries().size());
	}

	/** Confirming without a key reports that at the key field and keeps the entry pending. */
	public void testConfirmingWithoutAKeyIsRefusedAtTheField() {
		PendingEntry pending = start();

		_pending.confirm(pending);

		assertEquals(0, _config.getItems().size());
		assertEquals(1, _pending.entries().size());
		assertEquals(I18NConstants.ERROR_VALUE_REQUIRED, errorOf(pending).plain());
	}

	/** A key another entry already holds is refused the same way. */
	public void testConfirmingATakenKeyIsRefusedAtTheField() {
		PendingEntry first = start();
		name(first, "taken");
		_pending.confirm(first);

		PendingEntry second = start();
		name(second, "taken");
		_pending.confirm(second);

		assertEquals("The clashing entry must stay out of the collection.",
			Arrays.asList("taken"), committedNames());
		assertEquals(1, _pending.entries().size());
		assertEquals(I18NConstants.ERROR_DUPLICATE_KEY__VALUE, errorOf(second).plain());
	}

	/**
	 * Two pending entries may hold the same key while neither is confirmed - a key still being
	 * written has been claimed by nobody.
	 */
	public void testTwoPendingEntriesMayHoldTheSameKey() {
		PendingEntry first = start();
		PendingEntry second = start();
		name(first, "same");
		name(second, "same");

		assertEquals("Neither entry is in the collection, so neither key is taken.",
			0, _config.getItems().size());
		assertNull("Holding a key that is not yet claimed is no error.", errorOf(first));
		assertNull(errorOf(second));

		_pending.confirm(first);

		assertEquals(Arrays.asList("same"), committedNames());
		assertNull("The entry that took the key first is not the one at fault.", errorOf(first));
	}

	/**
	 * A key an existing entry already has is complained about while it is being typed, not only when
	 * the entry is confirmed.
	 *
	 * <p>
	 * Waiting for the confirmation makes the user finish an entry before learning that its name was
	 * never available. The complaint costs nothing while typing and is what every other form does.
	 * </p>
	 */
	public void testAKeyTakenByAnExistingEntryIsReportedWhileTyping() {
		Item existing = TypedConfiguration.newConfigItem(Item.class);
		existing.setName("taken");
		_value.add(existing);
		PendingEntry pending = start();

		name(pending, "taken");
		_pending.checkKeys();

		assertEquals(I18NConstants.ERROR_DUPLICATE_KEY__VALUE, errorOf(pending).plain());
		assertEquals("Complaining is not committing - the entry stays pending.",
			1, _pending.entries().size());
	}

	/** Two new entries carrying the same key are both told, since neither is more at fault. */
	public void testTwoNewEntriesWithTheSameKeyAreBothReported() {
		PendingEntry first = start();
		PendingEntry second = start();

		name(first, "same");
		name(second, "same");
		_pending.checkKeys();

		assertEquals(I18NConstants.ERROR_DUPLICATE_PENDING_KEY__VALUE, errorOf(first).plain());
		assertEquals(I18NConstants.ERROR_DUPLICATE_PENDING_KEY__VALUE, errorOf(second).plain());
	}

	/** Renaming one of them clears the complaint at both. */
	public void testRenamingClearsTheComplaintAtBothEnds() {
		PendingEntry first = start();
		PendingEntry second = start();
		name(first, "same");
		name(second, "same");
		_pending.checkKeys();

		name(second, "other");
		_pending.checkKeys();

		assertNull("The entry that kept its key is no longer in conflict.", errorOf(first));
		assertNull(errorOf(second));
	}

	/** An entry nobody has named yet is not complained about. */
	public void testAnUnnamedEntryIsNotReported() {
		PendingEntry pending = start();

		_pending.checkKeys();

		assertNull("An empty key is unfinished, not wrong.", errorOf(pending));
	}

	/** Confirming one of two clashing entries turns the other's complaint into the taken-key one. */
	public void testConfirmingOneTurnsTheOthersComplaintIntoATakenKey() {
		PendingEntry first = start();
		PendingEntry second = start();
		name(first, "same");
		name(second, "same");
		_pending.checkKeys();

		_pending.confirm(first);

		assertEquals("The key is now held by an entry that really is in the collection.",
			I18NConstants.ERROR_DUPLICATE_KEY__VALUE, errorOf(second).plain());
	}

	/** Discarding removes exactly the given entry and never touches the collection. */
	public void testDiscardingRemovesOnlyThatEntry() {
		PendingEntry first = start();
		PendingEntry second = start();

		_pending.discard(first);

		assertEquals(1, _pending.entries().size());
		assertSame(second, _pending.entries().get(0));
		assertEquals("Discarding never touches the collection - the entry was never in it.",
			0, _config.getItems().size());
	}

	/**
	 * A pending entry's item can be replaced, which the collection itself cannot do for it: a
	 * pending entry has no position there to replace.
	 */
	public void testReplacingAPendingEntrysItem() {
		PendingEntry pending = start();
		Item replacement = TypedConfiguration.newConfigItem(Item.class);
		replacement.setName("replaced");

		_pending.replaceEntry(pending, replacement);

		assertSame("The holder keeps its identity, so the closures of the render survive.",
			pending, _pending.entries().get(0));
		assertSame(replacement, pending.entry());

		withKeyField(pending);
		_pending.confirm(pending);

		assertEquals("Confirming takes the replacement, not what the entry started out as.",
			Arrays.asList("replaced"), committedNames());
	}

	/** Every operation that changes what is displayed asks for a re-render. */
	public void testEveryOperationRequestsARerender() {
		PendingEntry pending = start();
		assertEquals("Starting an entry renders it, expanded.",
			Arrays.asList(pending.entry()), _rendered);

		_rendered.clear();
		name(pending, "first");
		_pending.confirm(pending);
		assertEquals("Confirming renders the entry in its new place.",
			Arrays.asList(pending.entry()), _rendered);

		_rendered.clear();
		PendingEntry other = start();
		_rendered.clear();
		_pending.discard(other);
		assertEquals("Discarding renders with nothing to expand.",
			Arrays.asList((ConfigurationItem) null), _rendered);
	}

	/**
	 * Without a key, an entry of a list whose key is optional is confirmed as anonymous entry, any
	 * number of times, and anonymous siblings never make a key clash.
	 */
	public void testConfirmingWithoutAnOptionalKeyAddsAnonymousEntries() {
		OptionallyKeyedConfig config = TypedConfiguration.newConfigItem(OptionallyKeyedConfig.class);
		ConfigCollectionValue value =
			new ConfigCollectionValue(config, config.descriptor().getProperty(OptionallyKeyedConfig.ITEMS));
		ConfigPendingEntries pendingEntries = new ConfigPendingEntries(value, new ConfigFieldIndex(), _rendered::add);

		OptionalItem first = TypedConfiguration.newConfigItem(OptionalItem.class);
		OptionalItem second = TypedConfiguration.newConfigItem(OptionalItem.class);
		second.setName("");
		assertNull(pendingEntries.confirm(pendingEntries.start(first)));
		assertNull(pendingEntries.confirm(pendingEntries.start(second)));
		assertEquals(Arrays.asList(first, second), config.getItems());
		assertEquals(0, pendingEntries.entries().size());

		PendingEntry named = pendingEntries.start(TypedConfiguration.newConfigItem(OptionalItem.class));
		ConfigFieldModel keyField = new ConfigFieldModel(named.entry(), value.keyProperty(named.entry()));
		named.setKeyFieldModel(keyField);
		((OptionalItem) named.entry()).setName("named");
		pendingEntries.checkKeys();
		assertNull("Anonymous siblings never clash with a key.", keyField.getError());

		assertNull(pendingEntries.confirm(named));
		assertEquals(3, config.getItems().size());
		assertFalse(value.hasEntryWithKey("other"));
		assertTrue(value.hasEntryWithKey("named"));
	}

	/** A refused confirmation reports at the key field the latest render cycle handed over. */
	public void testTheErrorGoesToTheCurrentKeyField() {
		PendingEntry pending = start();
		ConfigFieldModel stale = _keyFields.get(pending);
		ConfigFieldModel current = new ConfigFieldModel(pending.entry(), keyProperty(pending));
		pending.setKeyFieldModel(current);

		_pending.confirm(pending);

		assertNotNull("The field of the current render cycle carries the error.", current.getError());
		assertNull("The field of an earlier render cycle is no longer displayed.", stale.getError());
	}

	/** Confirming all pending entries at once confirms each of them. */
	public void testConfirmPendingConfirmsEveryEntry() {
		ConfigFieldIndex index = new ConfigFieldIndex();
		PendingEntry first = start();
		name(first, "first");
		index.registerPending(first);
		PendingEntry second = start();
		name(second, "second");
		index.registerPending(second);

		assertNull(index.confirmPending());

		assertEquals(Arrays.asList("first", "second"), committedNames());
		assertEquals(0, _pending.entries().size());
	}

	/**
	 * An entry whose confirmation is refused stays pending with its reason, the others are
	 * confirmed anyway.
	 */
	public void testConfirmPendingReportsARefusedEntry() {
		ConfigFieldIndex index = new ConfigFieldIndex();
		PendingEntry unnamed = start();
		index.registerPending(unnamed);
		PendingEntry named = start();
		name(named, "named");
		index.registerPending(named);

		ResKey refusal = index.confirmPending();

		assertEquals(I18NConstants.ERROR_VALUE_REQUIRED__PROPERTY, refusal.plain());
		assertEquals(Arrays.asList("named"), committedNames());
		assertEquals(Arrays.asList(unnamed), _pending.entries());
		assertEquals(I18NConstants.ERROR_VALUE_REQUIRED, errorOf(unnamed).plain());
	}

	/**
	 * An entry is confirmed only after the pending entries inside it, and stays pending as long as
	 * one of them is refused: confirming it would rebuild the editor around it and drop what is
	 * still pending within.
	 */
	public void testConfirmPendingConfirmsInnerEntriesFirst() {
		ConfigFieldIndex index = new ConfigFieldIndex();
		GroupsConfig config = TypedConfiguration.newConfigItem(GroupsConfig.class);
		ConfigCollectionValue groups =
			new ConfigCollectionValue(config, config.descriptor().getProperty(GroupsConfig.GROUPS));
		ConfigPendingEntries pendingGroups = new ConfigPendingEntries(groups, index, any -> {
			// Nothing is displayed.
		});
		Group group = TypedConfiguration.newConfigItem(Group.class);
		group.setName("group");
		PendingEntry pendingGroup = pendingGroups.start(group);

		ConfigCollectionValue members =
			new ConfigCollectionValue(group, group.descriptor().getProperty(Group.MEMBERS));
		ConfigPendingEntries pendingMembers = new ConfigPendingEntries(members, index, any -> {
			// Nothing is displayed.
		});
		PendingEntry member = pendingMembers.start(TypedConfiguration.newConfigItem(Item.class));

		// The outer entry first, as it is rendered before anything inside it.
		index.registerPending(pendingGroup);
		index.registerPending(member);

		assertNotNull("The unnamed member must be refused.", index.confirmPending());
		assertTrue("The group must stay pending while a member inside it is.", config.getGroups().isEmpty());
		assertEquals(Arrays.asList(pendingGroup), pendingGroups.entries());
		assertEquals(Arrays.asList(member), pendingMembers.entries());

		name(member, "member");
		assertNull(index.confirmPending());

		assertEquals(1, config.getGroups().size());
		Group confirmed = config.getGroups().get(0);
		assertSame(group, confirmed);
		assertEquals(1, confirmed.getMembers().size());
		assertEquals("member", confirmed.getMembers().get(0).getName());
	}

	/**
	 * Inner first also where the inner entry is pending below an item already in the outer entry,
	 * which is no {@link com.top_logic.basic.config.container.ConfigPart} and so knows nothing of
	 * what holds it.
	 */
	public void testConfirmPendingConfirmsEntriesBelowAnIntermediateItemFirst() {
		ConfigFieldIndex index = new ConfigFieldIndex();
		assertFalse("The fixture must not be a ConfigPart.",
			com.top_logic.basic.config.container.ConfigPart.class.isAssignableFrom(Section.class));
		SectionedGroupsConfig config = TypedConfiguration.newConfigItem(SectionedGroupsConfig.class);
		ConfigCollectionValue groups =
			new ConfigCollectionValue(config, config.descriptor().getProperty(SectionedGroupsConfig.GROUPS));
		ConfigPendingEntries pendingGroups = new ConfigPendingEntries(groups, index, any -> {
			// Nothing is displayed.
		});
		SectionedGroup group = TypedConfiguration.newConfigItem(SectionedGroup.class);
		group.setName("group");
		Section section = TypedConfiguration.newConfigItem(Section.class);
		group.getSections().add(section);
		PendingEntry pendingGroup = pendingGroups.start(group);

		ConfigCollectionValue items =
			new ConfigCollectionValue(section, section.descriptor().getProperty(Section.ITEMS));
		ConfigPendingEntries pendingItems = new ConfigPendingEntries(items, index, any -> {
			// Nothing is displayed.
		});
		PendingEntry item = pendingItems.start(TypedConfiguration.newConfigItem(Item.class));

		// The outer entry first, as it is rendered before anything inside it.
		index.registerPending(pendingGroup);
		index.registerPending(item);

		assertNotNull("The unnamed item must be refused.", index.confirmPending());
		assertTrue("The group must stay pending while an item below it is.", config.getGroups().isEmpty());
		assertEquals(Arrays.asList(pendingGroup), pendingGroups.entries());
		assertEquals(Arrays.asList(item), pendingItems.entries());

		name(item, "item");
		assertNull(index.confirmPending());

		assertEquals(1, config.getGroups().size());
		Section confirmed = config.getGroups().get(0).getSections().get(0);
		assertEquals(1, confirmed.getItems().size());
		assertEquals("item", confirmed.getItems().get(0).getName());
	}

	/**
	 * While an entry is filled in, a mandatory value it lacks is found but not shown; confirming it
	 * is refused, shows the missing value at its field, and leaves the entry pending.
	 */
	public void testConfirmingRefusesAMissingValue() {
		CheckedFixture fixture = new CheckedFixture();
		PendingEntry pending = fixture.start("first");

		ConfigValidation.recheckWhileEditing(fixture._config, fixture._index);
		assertNull("A field not touched yet shows nothing.", fixture._label.getError());
		fixture._label.setRevealed(true);
		assertEquals("Once touched, the field shows the missing value.",
			I18NConstants.ERROR_VALUE_REQUIRED, fixture._label.getError());
		fixture._label.setRevealed(false);

		assertEquals(I18NConstants.ERROR_ENTRY_HAS_ERRORS, fixture._pending.confirm(pending));
		assertEquals("The refusal shows the missing value, also at a field not touched.",
			I18NConstants.ERROR_VALUE_REQUIRED, fixture._label.getError());
		assertEquals(Arrays.asList(pending), fixture._pending.entries());
		assertTrue(fixture._config.getItems().isEmpty());
	}

	/**
	 * A value a constraint rejects is shown while the entry is filled in and refuses the
	 * confirmation; once corrected, the finding is gone and the entry is confirmed.
	 */
	public void testConfirmingRefusesAViolatedConstraintUntilCorrected() {
		CheckedFixture fixture = new CheckedFixture();
		PendingEntry pending = fixture.start("first");
		CheckedItem entry = (CheckedItem) pending.entry();
		entry.setLabel("label");
		entry.setCount(-1);

		ConfigValidation.recheckWhileEditing(fixture._config, fixture._index);
		assertNotNull("A rejected value is shown at once.", fixture._count.getError());

		assertEquals(I18NConstants.ERROR_ENTRY_HAS_ERRORS, fixture._pending.confirm(pending));
		assertEquals(Arrays.asList(pending), fixture._pending.entries());
		assertTrue(fixture._config.getItems().isEmpty());

		entry.setCount(1);
		ConfigValidation.recheckWhileEditing(fixture._config, fixture._index);
		assertNull("The corrected value shows nothing.", fixture._count.getError());

		assertNull(fixture._pending.confirm(pending));
		assertEquals(Arrays.asList(entry), fixture._config.getItems());
		assertTrue(fixture._pending.entries().isEmpty());
	}

	/** A valid entry is confirmed as before. */
	public void testConfirmingTakesAValidEntry() {
		CheckedFixture fixture = new CheckedFixture();
		PendingEntry pending = fixture.start("first");
		((CheckedItem) pending.entry()).setLabel("label");

		assertNull(fixture._pending.confirm(pending));
		assertEquals(Arrays.asList(pending.entry()), fixture._config.getItems());
		assertNull(fixture._label.getError());
		assertNull(fixture._count.getError());
	}

	/** A missing key is refused as before, and the violations of the entry are shown with it. */
	public void testConfirmingShowsAMissingKeyAndTheViolationsOfTheEntry() {
		CheckedFixture fixture = new CheckedFixture();
		PendingEntry pending = fixture.start(null);

		ResKey refusal = fixture._pending.confirm(pending);

		assertEquals(I18NConstants.ERROR_VALUE_REQUIRED__PROPERTY, refusal.plain());
		assertEquals(I18NConstants.ERROR_VALUE_REQUIRED, fixture._keyField.getError());
		assertEquals(I18NConstants.ERROR_VALUE_REQUIRED, fixture._label.getError());
		assertEquals(Arrays.asList(pending), fixture._pending.entries());
	}

	/** A key already taken is refused as before, also where the entry itself is valid. */
	public void testConfirmingRefusesADuplicateKeyOfAValidEntry() {
		CheckedFixture fixture = new CheckedFixture();
		CheckedItem existing = TypedConfiguration.newConfigItem(CheckedItem.class);
		existing.setName("first");
		existing.setLabel("label");
		fixture._config.getItems().add(existing);
		PendingEntry pending = fixture.start("first");
		((CheckedItem) pending.entry()).setLabel("label");

		ResKey refusal = fixture._pending.confirm(pending);

		assertEquals(I18NConstants.ERROR_DUPLICATE_KEY__PROPERTY_VALUE, refusal.plain());
		assertEquals(I18NConstants.ERROR_DUPLICATE_KEY__VALUE, fixture._keyField.getError().plain());
		assertEquals(Arrays.asList(pending), fixture._pending.entries());
	}

	/**
	 * Handing the configuration over with an entry that has a violation is refused: the entry stays
	 * pending with the violation at its field, the collection is unchanged.
	 */
	public void testHandOverRefusesAnEntryWithAViolation() {
		CheckedFixture fixture = new CheckedFixture();
		PendingEntry pending = fixture.start("first");

		Refusal refusal = ConfigValidation.confirmPending(fixture._index);

		assertNotNull(refusal);
		assertEquals(I18NConstants.ERROR_ENTRY_NOT_TAKEN__REASON, refusal.message().plain());
		assertEquals(Arrays.asList(pending), fixture._pending.entries());
		assertTrue(fixture._config.getItems().isEmpty());
		assertEquals(I18NConstants.ERROR_VALUE_REQUIRED, fixture._label.getError());

		// The check of the configuration itself shows the violation of the entry, but leaves
		// refusing it to the confirmation.
		assertNull(ConfigValidation.refusalFor(fixture._config, fixture._index));
		assertEquals("A refused entry keeps its violations on display.",
			I18NConstants.ERROR_VALUE_REQUIRED, fixture._label.getError());
	}

	/** An entry stays pending as long as an entry inside it has a violation. */
	public void testAnInnerEntryWithAViolationKeepsTheOuterPending() {
		CheckedGroupsConfig config = TypedConfiguration.newConfigItem(CheckedGroupsConfig.class);
		ConfigFieldIndex index = new ConfigFieldIndex();
		ConfigCollectionValue groups =
			new ConfigCollectionValue(config, config.descriptor().getProperty(CheckedGroupsConfig.GROUPS));
		ConfigPendingEntries pendingGroups = new ConfigPendingEntries(groups, index, any -> {
			// Nothing is displayed.
		});
		CheckedGroup group = TypedConfiguration.newConfigItem(CheckedGroup.class);
		group.setName("group");
		PendingEntry pendingGroup = pendingGroups.start(group);

		ConfigCollectionValue items =
			new ConfigCollectionValue(group, group.descriptor().getProperty(CheckedGroup.ITEMS));
		ConfigPendingEntries pendingItems = new ConfigPendingEntries(items, index, any -> {
			// Nothing is displayed.
		});
		CheckedItem item = TypedConfiguration.newConfigItem(CheckedItem.class);
		item.setName("item");
		PendingEntry pendingItem = pendingItems.start(item);

		index.registerPending(pendingGroup);
		index.registerPending(pendingItem);

		assertNotNull("The item lacking its label must be refused.", index.confirmPending());
		assertTrue("The group must stay pending while an item inside it is.", config.getGroups().isEmpty());
		assertEquals(Arrays.asList(pendingGroup), pendingGroups.entries());
		assertEquals(Arrays.asList(pendingItem), pendingItems.entries());

		item.setLabel("label");
		assertNull(index.confirmPending());
		assertEquals(Arrays.asList(group), config.getGroups());
		assertEquals(Arrays.asList(item), group.getItems());
	}

	/**
	 * Confirming an entry with its own button confirms the entries pending inside it first, as
	 * handing the configuration over does, and keeps it pending while one of them is refused.
	 */
	public void testConfirmingAnOuterEntryConfirmsTheInnerEntriesFirst() {
		CheckedGroupsConfig config = TypedConfiguration.newConfigItem(CheckedGroupsConfig.class);
		ConfigFieldIndex index = new ConfigFieldIndex();
		ConfigCollectionValue groups =
			new ConfigCollectionValue(config, config.descriptor().getProperty(CheckedGroupsConfig.GROUPS));
		ConfigPendingEntries pendingGroups = new ConfigPendingEntries(groups, index, any -> {
			// Nothing is displayed.
		});
		CheckedGroup group = TypedConfiguration.newConfigItem(CheckedGroup.class);
		group.setName("group");
		PendingEntry pendingGroup = pendingGroups.start(group);

		ConfigCollectionValue items =
			new ConfigCollectionValue(group, group.descriptor().getProperty(CheckedGroup.ITEMS));
		ConfigPendingEntries pendingItems = new ConfigPendingEntries(items, index, any -> {
			// Nothing is displayed.
		});
		CheckedItem item = TypedConfiguration.newConfigItem(CheckedItem.class);
		item.setName("item");
		PendingEntry pendingItem = pendingItems.start(item);

		index.registerPending(pendingGroup);
		index.registerPending(pendingItem);

		assertEquals("The item lacking its label refuses the group.",
			I18NConstants.ERROR_ENTRY_HAS_ERRORS, pendingGroups.confirm(pendingGroup));
		assertTrue("The group must stay pending while an item inside it is.", config.getGroups().isEmpty());
		assertEquals(Arrays.asList(pendingGroup), pendingGroups.entries());
		assertEquals(Arrays.asList(pendingItem), pendingItems.entries());
		assertTrue(group.getItems().isEmpty());

		item.setLabel("label");
		assertNull(pendingGroups.confirm(pendingGroup));
		assertEquals(Arrays.asList(group), config.getGroups());
		assertEquals("The item pending inside the group is confirmed with it.", Arrays.asList(item),
			group.getItems());
		assertTrue(pendingItems.entries().isEmpty());
	}

	/**
	 * A collection of {@link CheckedItem}s with one pending entry whose fields are registered in an
	 * index, as the editor renders it.
	 */
	private static final class CheckedFixture {

		final CheckedConfig _config = TypedConfiguration.newConfigItem(CheckedConfig.class);

		final ConfigFieldIndex _index = new ConfigFieldIndex();

		final ConfigCollectionValue _value =
			new ConfigCollectionValue(_config, _config.descriptor().getProperty(CheckedConfig.ITEMS));

		final ConfigPendingEntries _pending = new ConfigPendingEntries(_value, _index, any -> {
			// Nothing is displayed.
		});

		ConfigFieldModel _keyField;

		ConfigFieldModel _label;

		ConfigFieldModel _count;

		/** Starts an entry with the given key and registers its fields. */
		PendingEntry start(String name) {
			CheckedItem entry = TypedConfiguration.newConfigItem(CheckedItem.class);
			if (name != null) {
				entry.setName(name);
			}
			PendingEntry pending = _pending.start(entry);
			_keyField = register(entry, CheckedItem.NAME);
			pending.setKeyFieldModel(_keyField);
			_label = register(entry, CheckedItem.LABEL);
			_count = register(entry, CheckedItem.COUNT);
			_index.registerPending(pending);
			return pending;
		}

		private ConfigFieldModel register(ConfigurationItem item, String propertyName) {
			PropertyDescriptor property = item.descriptor().getProperty(propertyName);
			ConfigFieldModel model = new ConfigFieldModel(item, property);
			_index.register(item, property, model);
			return model;
		}
	}

	private PropertyDescriptor keyProperty(PendingEntry pending) {
		return _value.keyProperty(pending.entry());
	}

	/** The error the entry's current key field carries, or {@code null} if it carries none. */
	private ResKey errorOf(PendingEntry pending) {
		return _keyFields.get(pending).getError();
	}

	/** Suite requiring {@link TypeIndex} and {@link ThreadContextManager} for label resolution. */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestConfigPendingEntries.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE));
	}
}
