/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TransientObject;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.impl.TypedObjectClasses;
import com.top_logic.model.search.expr.Update;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.tool.execution.service.CommandApprovalService;
import com.top_logic.util.error.TopLogicException;

/**
 * Lean overlay over a persistent {@link TLObject} that intercepts writes.
 *
 * <p>
 * Unchanged attributes delegate to the base object. Changed attributes are stored in a local map.
 * This serves as the transient editing buffer for the form system.
 * </p>
 *
 * <p>
 * The overlay stands for the object it wraps: it reports that object as its
 * {@link #getEditedObject() edited object} and shares its {@link #tId() identity}. An algorithm
 * receiving the editing buffer instead of the object - most notably a {@link ConstraintCheck}
 * comparing the checked object with objects found in the database - therefore recognizes the edited
 * object instead of treating it as a stranger.
 * </p>
 *
 * <p>
 * A change of an attribute value made through {@link #tUpdate(TLStructuredTypePart, Object)} or
 * {@link #revert(TLStructuredTypePart)} is announced to the registered {@link ValueChangeListener}s,
 * whoever made it: a field the user edits, or code writing the overlay directly, such as an
 * {@link com.top_logic.model.annotate.AttributeValueListener}. Ending the edit - transferring the
 * changes to the base object ({@link #apply()}, {@link #applyToBuffer()}) or discarding all of them
 * ({@link #reset()}) - changes no value seen through the overlay and announces nothing.
 * </p>
 *
 * <p>
 * An attribute with a {@link StorageWithFallback} keeps its explicit value in the
 * {@link StorageWithFallback#getStorageAttr() storage attribute}. A change of the storage attribute
 * is a change of the attribute with fallback as well, whether it is written through the attribute
 * with fallback or directly: it is announced for both attributes, and both are
 * {@link #isChanged(TLStructuredTypePart) changed}.
 * </p>
 *
 * <p>
 * An attribute and all its overrides share one value: a value written through an override is read
 * through the overridden attribute and vice versa. A change is announced for the attribute it was
 * written through.
 * </p>
 */
public class TLObjectOverlay extends TransientObject implements TLFormObjectBase {

	/**
	 * Parameter types of the constructor {@link #TLObjectOverlay(TLObject)}.
	 */
	private static final Class<?>[] CONSTRUCTOR_SIGNATURE = { TLObject.class };

	private final TLObject _base;

	/**
	 * The changed values, indexed by the {@link TLStructuredTypePart#getDefinition() definition} of
	 * their attribute.
	 *
	 * <p>
	 * An attribute and its overrides share one value, whichever of them it is written or read
	 * through.
	 * </p>
	 */
	private final Map<TLStructuredTypePart, Object> _changes = new LinkedHashMap<>();

	/**
	 * The keys of {@link #_changes} whose value differed from the one of the base object when it was
	 * written, see {@link #holdsInput()}.
	 */
	private final Set<TLStructuredTypePart> _inputs = new HashSet<>();

	/**
	 * Whether {@link #checkApply()} found the {@link #_changes} approved as they are now, so that
	 * {@link #apply()} does not ask again after the save has written other objects.
	 */
	private boolean _approved;

	private final List<ValueChangeListener> _valueChangeListeners = new ArrayList<>();

	/**
	 * The attributes with a {@link StorageWithFallback} of the type of this overlay, indexed by the
	 * definition of their {@link StorageWithFallback#getStorageAttr() storage attribute}, and of the
	 * storage attribute of a storage attribute that has a fallback itself.
	 *
	 * <p>
	 * Computed on first use, see {@link #withFallbackToAnnounce(TLStructuredTypePart)}.
	 * </p>
	 */
	private Map<TLStructuredTypePart, List<TLStructuredTypePart>> _withFallback;

	/**
	 * @see #isReceivingTransfer()
	 */
	private boolean _receivingTransfer;

	/**
	 * Listener informed about a change of an attribute value of a {@link TLObjectOverlay}.
	 *
	 * @see TLObjectOverlay#addValueChangeListener(ValueChangeListener)
	 */
	public interface ValueChangeListener {

		/**
		 * Called after the value of the given attribute seen through the overlay has changed.
		 *
		 * @param overlay
		 *        The overlay whose value changed.
		 * @param part
		 *        The changed attribute.
		 * @param oldValue
		 *        The value before the change.
		 * @param newValue
		 *        The value after the change.
		 */
		void onValueChanged(TLObjectOverlay overlay, TLStructuredTypePart part, Object oldValue, Object newValue);
	}

	/**
	 * Creates a new overlay over the given base object.
	 *
	 * @param base
	 *        The persistent object to overlay. Must not be {@code null}.
	 */
	public TLObjectOverlay(TLObject base) {
		_base = base;
	}

	/**
	 * Creates a new overlay over the given base object that implements the generated Java
	 * interfaces of the type of the base object, see {@link TypedObjectClasses}.
	 *
	 * @param base
	 *        The object to overlay. Must not be {@code null}.
	 * @return The new overlay, an instance of {@link TLObjectOverlay}.
	 */
	public static TLObjectOverlay newOverlay(TLObject base) {
		return TypedObjectClasses.newInstance(TLObjectOverlay.class, base.tType(), CONSTRUCTOR_SIGNATURE, base);
	}

	/**
	 * The object the given one stands for outside every edit: the object an overlay wraps - looking
	 * through overlays over overlays -, any other object itself.
	 */
	public static Object originalObject(Object object) {
		Object result = object;
		while (result instanceof TLObjectOverlay overlay) {
			result = overlay.getBase();
		}
		return result;
	}

	@Override
	public TLStructuredType tType() {
		return _base.tType();
	}

	@Override
	public boolean isCreate() {
		return false;
	}

	@Override
	public TLObject getEditedObject() {
		return getBase();
	}

	@Override
	public String getDomain() {
		return null;
	}

	/**
	 * The {@link #getEditedObject() edited object}, whose life-cycle information this overlay
	 * reports: a new object has none.
	 */
	@Override
	protected TLObject persistentCounterpart() {
		return _base;
	}

	/**
	 * The identity of the {@link #getEditedObject() edited object}.
	 *
	 * @implNote Sharing the identity makes the overlay {@link #equals(Object) equal} to the object
	 *           it stands for, so an algorithm comparing the edited object with objects read from
	 *           the database (e.g. a uniqueness check) does not report a conflict of the object
	 *           with itself.
	 */
	@Override
	public ObjectKey tId() {
		return _base.tId();
	}

	/**
	 * Whether the {@link #getEditedObject() edited object} is valid.
	 *
	 * <p>
	 * An overlay is valid exactly as long as the object it stands for: an overlay of a deleted
	 * object is not valid.
	 * </p>
	 */
	@Override
	public boolean tValid() {
		return _base.tValid();
	}

	@Override
	public KnowledgeItem tHandle() {
		return _base.tHandle();
	}

	@Override
	public TLObject tContainer() {
		return _base.tContainer();
	}

	@Override
	public TLReference tContainerReference() {
		return _base.tContainerReference();
	}

	/**
	 * The objects referring to the {@link #getEditedObject() edited object} through the given
	 * reference.
	 *
	 * <p>
	 * The overlay stands for the object it wraps, and who refers to that object is answered by the
	 * database: an edit pending in the form changes what the object holds, not what holds it. An
	 * options or constraint expression navigating backwards from the edited object therefore sees
	 * the same referrers here as it would see on the object itself.
	 * </p>
	 */
	@Override
	public Set<? extends TLObject> tReferers(TLReference ref) {
		return _base.tReferers(ref);
	}

	/**
	 * The value of the given attribute as edited in this overlay.
	 *
	 * <p>
	 * A changed attribute delivers the buffered value, an unchanged one the value of the base
	 * object. A {@link TLStructuredTypePart#isDerived() derived} attribute is computed by its
	 * storage on the base object in a {@link TracingScope} that resolves the base object to this
	 * overlay (see {@link TracingScope#computeOnOverlay(TLObject, TLObject, TLStructuredTypePart)}),
	 * so that the storage receives the base object and still reflects the edits buffered here.
	 * </p>
	 *
	 * <p>
	 * In a {@link TracingScope}, the read is reported to the scope's trace, and answered by the overlay
	 * on top of this one, if the scope has one, see
	 * {@link TracingScope#readOverlay(TLObject, TLStructuredTypePart)}.
	 * </p>
	 */
	@Override
	public Object tValue(TLStructuredTypePart part) {
		TracingScope scope = TracingScope.current();
		if (scope != null) {
			Object result = scope.readOverlay(this, part);
			if (result != TracingScope.PLAIN) {
				return result;
			}
		}
		return getFieldValue(part);
	}

	/**
	 * Records the given value as the change of the given attribute.
	 *
	 * <p>
	 * The value of an attribute with a {@link StorageWithFallback} is its explicit value, which is
	 * recorded where the storage keeps it (e.g. a storage attribute of its own), so that it is
	 * found again by {@link StorageWithFallback#getExplicitValue(TLObject, TLStructuredTypePart)}.
	 * </p>
	 *
	 * <p>
	 * When the value seen through the overlay changes, the {@link ValueChangeListener}s are
	 * informed after the value is recorded. A change of a storage attribute is announced for the
	 * attributes with fallback keeping their explicit value in it as well, after the change of the
	 * storage attribute.
	 * </p>
	 */
	@Override
	public void tUpdate(TLStructuredTypePart part, Object value) {
		if (part.getStorageImplementation() instanceof StorageWithFallback fallback) {
			// Writing the storage attribute announces the change of this attribute.
			fallback.setExplicitValue(this, part, value);
			return;
		}
		List<TLStructuredTypePart> withFallback = withFallbackToAnnounce(part);
		Object oldValue = valueBeforeChange(part);
		List<Object> oldFallbackValues = valuesBeforeChange(withFallback);
		record(part, value);
		fireValueChanged(part, oldValue);
		fireValuesChanged(withFallback, oldFallbackValues);
	}

	private void record(TLStructuredTypePart part, Object value) {
		TLStructuredTypePart definition = part.getDefinition();
		_changes.put(definition, value);
		_approved = false;
		if (!tValid() || isChange(part, value, baseValue(part))) {
			_inputs.add(definition);
		} else {
			_inputs.remove(definition);
		}
	}

	private void clearChanges() {
		_changes.clear();
		_inputs.clear();
		_approved = false;
	}

	/**
	 * The attributes with a {@link StorageWithFallback} of the type of this overlay that keep their
	 * explicit value in the given attribute, if a listener is to be informed about their change.
	 */
	private List<TLStructuredTypePart> withFallbackToAnnounce(TLStructuredTypePart storageAttr) {
		if (_valueChangeListeners.isEmpty()) {
			return Collections.emptyList();
		}
		if (_withFallback == null) {
			Map<TLStructuredTypePart, List<TLStructuredTypePart>> index = new HashMap<>();
			for (TLStructuredTypePart part : tType().getAllParts()) {
				for (TLStructuredTypePart storage : StorageWithFallback.getStorageAttributes(tType(), part)) {
					index.computeIfAbsent(storage.getDefinition(), x -> new ArrayList<>()).add(part);
				}
			}
			_withFallback = index;
		}
		return _withFallback.getOrDefault(storageAttr.getDefinition(), Collections.emptyList());
	}

	/**
	 * Registers a listener for the value changes of this overlay.
	 *
	 * @see #removeValueChangeListener(ValueChangeListener)
	 */
	public void addValueChangeListener(ValueChangeListener listener) {
		_valueChangeListeners.add(listener);
	}

	/**
	 * Deregisters a listener added with {@link #addValueChangeListener(ValueChangeListener)}.
	 */
	public void removeValueChangeListener(ValueChangeListener listener) {
		_valueChangeListeners.remove(listener);
	}

	/**
	 * The value of the given attribute before a change, read only if a listener is to be informed
	 * about the change.
	 */
	private Object valueBeforeChange(TLStructuredTypePart part) {
		return _valueChangeListeners.isEmpty() ? null : getFieldValue(part);
	}

	/**
	 * The values of the given attributes before a change, see
	 * {@link #valueBeforeChange(TLStructuredTypePart)}.
	 */
	private List<Object> valuesBeforeChange(List<TLStructuredTypePart> parts) {
		if (parts.isEmpty()) {
			return Collections.emptyList();
		}
		List<Object> result = new ArrayList<>(parts.size());
		for (TLStructuredTypePart part : parts) {
			result.add(valueBeforeChange(part));
		}
		return result;
	}

	/**
	 * Informs the {@link ValueChangeListener}s about a change of each of the given attributes, see
	 * {@link #fireValueChanged(TLStructuredTypePart, Object)}.
	 *
	 * @param parts
	 *        The attributes possibly changed.
	 * @param oldValues
	 *        The values of the attributes before the change, in the order of the attributes.
	 */
	private void fireValuesChanged(List<TLStructuredTypePart> parts, List<Object> oldValues) {
		for (int n = 0, cnt = parts.size(); n < cnt; n++) {
			fireValueChanged(parts.get(n), oldValues.get(n));
		}
	}

	/**
	 * Informs the {@link ValueChangeListener}s about a change of the given attribute, if its value
	 * seen through this overlay differs from the given value it had before.
	 *
	 * <p>
	 * Values are compared like for {@link #isModified(TLStructuredTypePart)}: replacing referenced
	 * objects by their overlays is no change.
	 * </p>
	 */
	private void fireValueChanged(TLStructuredTypePart part, Object oldValue) {
		if (_valueChangeListeners.isEmpty()) {
			return;
		}
		Object newValue = getFieldValue(part);
		if (!isChange(part, newValue, oldValue)) {
			return;
		}
		for (ValueChangeListener listener : new ArrayList<>(_valueChangeListeners)) {
			listener.onValueChanged(this, part, oldValue, newValue);
		}
	}

	/**
	 * The value this overlay holds for the given attribute: the buffered value of a changed
	 * attribute, the value of the base object otherwise.
	 *
	 * <p>
	 * A {@link TLStructuredTypePart#isDerived() derived} attribute that is not changed is computed
	 * over the edits of this overlay, see {@link #tValue(TLStructuredTypePart)}. In contrast to
	 * {@link #tValue(TLStructuredTypePart)}, the read of this overlay itself is not reported to a
	 * {@link TracingScope}.
	 * </p>
	 *
	 * <p>
	 * An attribute with a {@link StorageWithFallback} is read by its storage from this overlay: its
	 * explicit value as buffered here, or its fallback value computed over the edits of this overlay
	 * if no explicit value is set. The attributes the storage reads are reported to a
	 * {@link TracingScope}.
	 * </p>
	 */
	@Override
	public Object getFieldValue(TLStructuredTypePart attribute) {
		if (attribute.getStorageImplementation() instanceof StorageWithFallback fallback) {
			// The explicit value is buffered where the storage keeps it, see tUpdate(), and the
			// fallback follows the edits of this overlay.
			return fallback.getAttributeValue(this, attribute);
		}
		TLStructuredTypePart definition = attribute.getDefinition();
		if (_changes.containsKey(definition)) {
			return _changes.get(definition);
		}
		if (attribute.isDerived()) {
			return TracingScope.computeOnOverlay(_base, this, attribute);
		}
		return baseValue(attribute);
	}

	@Override
	public Object getBaseValue(TLStructuredTypePart attribute) {
		return baseValue(attribute);
	}

	@Override
	public Object defaultValue(TLStructuredTypePart part) {
		return baseValue(part);
	}

	/**
	 * The value of the given attribute of the base object.
	 *
	 * <p>
	 * Read through {@link TracingScope#readBase(TLObject, TLStructuredTypePart)}, so that the read
	 * is neither reported to a {@link TracingScope} nor redirected back to this overlay.
	 * </p>
	 */
	private Object baseValue(TLStructuredTypePart part) {
		return TracingScope.readBase(_base, part);
	}

	/**
	 * Whether this overlay holds changes, no matter whether they can still be stored.
	 *
	 * <p>
	 * The same as {@link #isDirty()} while the base object exists. An overlay of a deleted object is
	 * not dirty, but may hold input that is lost with the object; whoever drops it tells the user.
	 * </p>
	 */
	public boolean holdsInput() {
		if (tValid()) {
			return isDirty();
		}
		if (!_inputs.isEmpty()) {
			return true;
		}
		// The buffers of changed parts stand for the parts the base object held.
		for (Object value : _changes.values()) {
			for (Object element : value instanceof Collection<?> values ? values : Collections.singletonList(value)) {
				if (element instanceof TLObjectOverlay part && part.holdsInput()) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * The recorded changes that can be stored: none, once the base object is deleted.
	 */
	private Map<TLStructuredTypePart, Object> storableChanges() {
		return _changes.isEmpty() || !tValid() ? Collections.emptyMap() : _changes;
	}

	/**
	 * Whether any attribute holds a value that differs from the base object's value.
	 *
	 * <p>
	 * An overlay of a deleted object is not {@link #tValid() valid} and holds no change: nothing of
	 * it can be stored any more, see {@link #holdsInput()}.
	 * </p>
	 *
	 * <p>
	 * A stored value equal to the base value does not count as a change: writing back an unchanged
	 * value (e.g. a composition table registering its unmodified row list on edit-mode entry, or an
	 * edit that is typed and reverted) leaves the overlay clean.
	 * </p>
	 *
	 * <p>
	 * An overlay stands for the object it wraps, so a reference value that only replaces objects by
	 * their overlays is no change either. Edits <em>within</em> a referenced object are tracked by
	 * that object's own overlay, not by the reference holding it.
	 * </p>
	 *
	 * <p>
	 * The same values in another order are a change only for an attribute that defines an order, see
	 * {@link #isChange(TLStructuredTypePart, Object, Object)}.
	 * </p>
	 */
	public boolean isDirty() {
		for (Map.Entry<TLStructuredTypePart, Object> entry : storableChanges().entrySet()) {
			TLStructuredTypePart part = getOwnPart(entry.getKey());
			if (isChange(part, entry.getValue(), baseValue(part))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the stored value differs from the base value as a value of the given attribute,
	 * comparing overlays by the objects they stand for.
	 *
	 * <p>
	 * The values of a {@link TLStructuredTypePart#isMultiple() multiple} attribute that is not
	 * {@link TLStructuredTypePart#isOrdered() ordered} are compared without regard to their order,
	 * in which the storage delivers them arbitrarily. How often a value occurs always counts.
	 * </p>
	 *
	 * @param part
	 *        The attribute holding the values. {@code null} for values without attribute, whose order
	 *        counts.
	 */
	public static boolean isChange(TLStructuredTypePart part, Object stored, Object baseValue) {
		if (stored instanceof Collection<?> storedValues && baseValue instanceof Collection<?> baseValues) {
			List<Object> storedObjects = resolveAll(storedValues);
			List<Object> baseObjects = resolveAll(baseValues);
			if (part != null && part.isMultiple() && !part.isOrdered()) {
				return !CollectionUtil.toMultiSet(storedObjects).equals(CollectionUtil.toMultiSet(baseObjects));
			}
			return !storedObjects.equals(baseObjects);
		}
		return !Objects.equals(resolve(stored), resolve(baseValue));
	}

	private static List<Object> resolveAll(Collection<?> values) {
		List<Object> result = new ArrayList<>(values.size());
		for (Object value : values) {
			result.add(resolve(value));
		}
		return result;
	}

	/**
	 * The object an overlay stands for; any other value unchanged.
	 */
	private static Object resolve(Object value) {
		return value instanceof TLObjectOverlay overlay ? overlay.getBase() : value;
	}

	/**
	 * Whether the given attribute has been changed in this overlay.
	 *
	 * <p>
	 * An attribute with a {@link StorageWithFallback} is changed, if its
	 * {@link StorageWithFallback#getStorageAttr() storage attribute} is.
	 * </p>
	 */
	public boolean isChanged(TLStructuredTypePart part) {
		if (part.getStorageImplementation() instanceof StorageWithFallback fallback) {
			return isChanged(getOwnPart(fallback.getStorageAttr()));
		}
		return _changes.containsKey(part.getDefinition());
	}

	/**
	 * The attributes this overlay holds a value for, in the order they were first written; none for
	 * an overlay of a deleted object, see {@link #isDirty()}.
	 *
	 * @see #isChanged(TLStructuredTypePart)
	 */
	public List<TLStructuredTypePart> getChangedParts() {
		Map<TLStructuredTypePart, Object> changes = storableChanges();
		List<TLStructuredTypePart> result = new ArrayList<>(changes.size());
		for (TLStructuredTypePart definition : changes.keySet()) {
			result.add(getOwnPart(definition));
		}
		return result;
	}

	/**
	 * The attribute of the type of this overlay sharing its value with the given attribute: the
	 * attribute of the type with the same {@link TLStructuredTypePart#getDefinition() definition},
	 * the given attribute itself if the type has no such attribute.
	 *
	 * <p>
	 * The changes are kept under the definition of the attribute they were written through. They
	 * are reported and transferred through the attribute of the type of this overlay, which carries
	 * the annotations and the storage of the attribute for this object.
	 * </p>
	 */
	public TLStructuredTypePart getOwnPart(TLStructuredTypePart part) {
		return getOwnPart(tType(), part);
	}

	/**
	 * The attribute of the given type sharing its value with the given attribute, see
	 * {@link #getOwnPart(TLStructuredTypePart)}.
	 */
	static TLStructuredTypePart getOwnPart(TLStructuredType type, TLStructuredTypePart part) {
		TLStructuredTypePart definition = part.getDefinition();
		TLStructuredTypePart own = type.getPart(definition.getName());
		if (own != null && own.getDefinition().equals(definition)) {
			return own;
		}
		return part;
	}

	/**
	 * Whether the value this overlay holds for the given attribute differs from the value of the
	 * base object, comparing overlays by the objects they stand for.
	 *
	 * <p>
	 * A reference value that only replaces objects by their overlays is no modification: what
	 * changed is within the referenced objects, which their own overlays hold.
	 * </p>
	 *
	 * <p>
	 * An attribute with a {@link StorageWithFallback} is modified, if its explicit value is: the value
	 * of its {@link StorageWithFallback#getStorageAttr() storage attribute}.
	 * </p>
	 *
	 * @see #isDirty()
	 */
	public boolean isModified(TLStructuredTypePart part) {
		if (part.getStorageImplementation() instanceof StorageWithFallback fallback) {
			return isModified(getOwnPart(fallback.getStorageAttr()));
		}
		TLStructuredTypePart definition = part.getDefinition();
		Map<TLStructuredTypePart, Object> changes = storableChanges();
		return changes.containsKey(definition) && isChange(part, changes.get(definition), baseValue(part));
	}

	/**
	 * Transfers all accumulated changes to a base object that is itself an editing buffer - another
	 * overlay or a transient object - and discards them here.
	 *
	 * <p>
	 * No rights are checked: nothing is stored, the base object only buffers the changes as well.
	 * The rights are checked when the changes are stored.
	 * </p>
	 *
	 * @throws IllegalStateException
	 *         If the base object is a persistent object, see {@link #apply()}.
	 */
	public void applyToBuffer() {
		if (!(_base instanceof TLObjectOverlay) && !_base.tTransient()) {
			throw new IllegalStateException("The base of an overlay is no editing buffer: " + _base);
		}
		transferChanges();
		clearChanges();
	}

	/**
	 * Writes all accumulated changes to the base object.
	 *
	 * <p>
	 * A stored object receives only the values that {@link #isModified(TLStructuredTypePart)
	 * differ} from its own before the first one is written, a base that is an editing buffer
	 * receives all.
	 * </p>
	 *
	 * <p>
	 * A base that is an overlay itself {@link #isReceivingTransfer() receives a transfer} while
	 * the values are written.
	 * </p>
	 */
	private void transferChanges() {
		TLObjectOverlay receiver = _base instanceof TLObjectOverlay overlay ? overlay : null;
		boolean store = receiver == null && !_base.tTransient();
		Map<TLStructuredTypePart, Object> values = new LinkedHashMap<>();
		for (Map.Entry<TLStructuredTypePart, Object> entry : storableChanges().entrySet()) {
			TLStructuredTypePart part = getOwnPart(entry.getKey());
			if (!store || isModified(part)) {
				values.put(part, entry.getValue());
			}
		}
		boolean before = receiver != null && receiver._receivingTransfer;
		if (receiver != null) {
			receiver._receivingTransfer = true;
		}
		try {
			for (Map.Entry<TLStructuredTypePart, Object> entry : values.entrySet()) {
				_base.tUpdate(entry.getKey(), entry.getValue());
			}
		} finally {
			if (receiver != null) {
				receiver._receivingTransfer = before;
			}
		}
	}

	/**
	 * Whether the values currently written to this overlay are transferred from an overlay over it
	 * that ends its edit ({@link #apply()}, {@link #applyToBuffer()}), e.g. a dialog storing its
	 * changes into the buffer of a row.
	 *
	 * <p>
	 * The values were entered and reacted to in the overlay they come from: a
	 * {@link ValueChangeListener} learns about the transferred values to show them, but takes them
	 * as no new edit.
	 * </p>
	 */
	public boolean isReceivingTransfer() {
		return _receivingTransfer;
	}

	/**
	 * Ensures that the current user may write all changes {@link #apply()} would transfer.
	 *
	 * <p>
	 * Every attribute whose value {@link #isDirty() differs} from the base value must be writable
	 * for the current user, see {@link Update#checkWritePermission(TLObject, TLStructuredTypePart)}.
	 * A buffered value equal to the base value is no change and needs no right.
	 * </p>
	 *
	 * <p>
	 * A changed reference must not add an object the current user may not discover, see
	 * {@link DiscoverRight#checkNewTargets(TLObject, TLStructuredTypePart, Object)}. Objects the reference
	 * already holds may stay, also when the user cannot discover them (e.g. the masked elements of
	 * a reference field).
	 * </p>
	 *
	 * <p>
	 * The {@link CommandApprovalService} must not refuse to modify the edited object in the state it
	 * is stored in, see {@link StoreRights#checkModification(TLObject)}. It is asked once for all
	 * changes, after the rights.
	 * </p>
	 *
	 * <p>
	 * A save writing several overlays checks all of them before the first one is applied, so a
	 * refused save leaves every overlay with its changes.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If the current user is not allowed to modify one of the changed attributes, or a changed
	 *         reference adds an object the user may not discover, or an approval rule refuses to
	 *         modify the object.
	 */
	public void checkApply() {
		_approved = false;
		if (checkRights()) {
			StoreRights.checkModification(_base);
		}
		_approved = true;
	}

	/**
	 * Checks the rights of the current user to make the changes, see {@link #checkApply()}.
	 *
	 * @return Whether there is a change.
	 */
	private boolean checkRights() {
		boolean changed = false;
		for (Map.Entry<TLStructuredTypePart, Object> entry : storableChanges().entrySet()) {
			TLStructuredTypePart part = getOwnPart(entry.getKey());
			Object value = entry.getValue();
			if (isChange(part, value, baseValue(part))) {
				Update.checkWritePermission(_base, part);
				// Rows of a composition are buffered in overlays, which stand for their objects.
				DiscoverRight.checkNewTargets(_base, part,
					value instanceof Collection<?> values ? resolveAll(values) : resolve(value));
				changed = true;
			}
		}
		return changed;
	}

	/**
	 * Transfers all accumulated changes to the base object.
	 *
	 * <p>
	 * The changes are {@link #checkApply() checked} before the first value is written, so a refused
	 * write leaves the base object and this overlay untouched. A save writing several objects checks
	 * all of them before: then only the rights are checked again, as an approval rule would see what
	 * the save has written already.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If one of the changes is refused, see {@link #checkApply()}.
	 */
	public void apply() {
		if (_approved) {
			checkRights();
		} else {
			checkApply();
		}
		transferChanges();
		// The base now holds all values, so the overlay has no unsaved changes anymore. Reads
		// delegate to the base, and dirty tracking reports a clean state.
		clearChanges();
	}

	/**
	 * Discards the change of the given attribute. Afterwards, reads of the attribute delegate to the
	 * base object again.
	 *
	 * <p>
	 * When the value seen through the overlay changes thereby, the {@link ValueChangeListener}s are
	 * informed, like for {@link #tUpdate(TLStructuredTypePart, Object)}.
	 * </p>
	 *
	 * <p>
	 * The change of an attribute with a {@link StorageWithFallback} is the change of its
	 * {@link StorageWithFallback#getStorageAttr() storage attribute}, which is discarded.
	 * </p>
	 *
	 * @param part
	 *        The attribute whose change is discarded.
	 */
	public void revert(TLStructuredTypePart part) {
		if (part.getStorageImplementation() instanceof StorageWithFallback fallback) {
			revert(getOwnPart(fallback.getStorageAttr()));
			return;
		}
		TLStructuredTypePart definition = part.getDefinition();
		if (!_changes.containsKey(definition)) {
			return;
		}
		List<TLStructuredTypePart> withFallback = withFallbackToAnnounce(part);
		Object oldValue = valueBeforeChange(part);
		List<Object> oldFallbackValues = valuesBeforeChange(withFallback);
		_changes.remove(definition);
		_inputs.remove(definition);
		_approved = false;
		fireValueChanged(part, oldValue);
		fireValuesChanged(withFallback, oldFallbackValues);
	}

	/**
	 * Discards all accumulated changes. After reset, all reads delegate to the base object again.
	 */
	public void reset() {
		clearChanges();
	}

	/**
	 * The base object this overlay wraps.
	 *
	 * @see #getEditedObject()
	 */
	public TLObject getBase() {
		return _base;
	}
}
