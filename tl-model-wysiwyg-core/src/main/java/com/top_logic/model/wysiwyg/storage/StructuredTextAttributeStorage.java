/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.wysiwyg.storage;

import static com.top_logic.basic.shared.collection.factory.CollectionFactoryShared.*;
import static com.top_logic.layout.wysiwyg.ui.StructuredText.*;

import java.io.IOException;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.exception.I18NException;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.dob.MetaObject;
import com.top_logic.element.meta.AssociationStorageDescriptor;
import com.top_logic.element.meta.ChangeLocator;
import com.top_logic.element.meta.DefaultAssociationStorageDescriptor;
import com.top_logic.element.meta.kbbased.storage.AbstractStorage;
import com.top_logic.element.meta.kbbased.storage.ColumnStorage;
import com.top_logic.element.meta.kbbased.storage.StorageAttributeName;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.wysiwyg.ui.StructuredText;
import com.top_logic.layout.wysiwyg.ui.StructuredTextUtil;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.access.WithStorageAttribute;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link AbstractStorage} to store source code and images for a HTML attribute.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class StructuredTextAttributeStorage<C extends StructuredTextAttributeStorage.Config<?>>
		extends CommonStructuredTextAttributeStorage<C> implements ColumnStorage {

	private static final Collection<? extends Class<?>> COMPATIBLE_TYPES =
		Arrays.asList(StructuredText.class, HTMLFragment.class, CharSequence.class);

	/**
	 * Configuration options for {@link StructuredTextAttributeStorage}.
	 */
	@TagName("structured-text-storage")
	public interface Config<I extends StructuredTextAttributeStorage<?>>
			extends CommonStructuredTextAttributeStorage.Config<I>, WithStorageAttribute {
		// Pure sum interface.
	}

	/** Name of the database table storing the images. */
	public static final String HTML_ATTRIBUTE_STORAGE = "HTMLAttributeStorage";

	private StorageAttributeName _storageAttribute;

	private List<DefaultAssociationStorageDescriptor> _storageDescriptors =
		Collections.singletonList(newImageDescriptor(HTML_ATTRIBUTE_STORAGE));

	/**
	 * @param context
	 *        {@link InstantiationContext} context to instantiate sub configurations.
	 * @param config
	 *        {@link com.top_logic.element.meta.AbstractStorageBase.Config} for the
	 *        {@link StructuredTextAttributeStorage}.
	 */
	public StructuredTextAttributeStorage(InstantiationContext context, C config) {
		super(context, config);
	}

	@Override
	public void init(TLStructuredTypePart attribute) {
		super.init(attribute);

		_storageAttribute = StorageAttributeName.of(getConfig(), attribute);
		_storageDescriptors.forEach(descriptor -> descriptor.checkKeyAttributes(attribute));
	}

	@Override
	public String getStorageAttribute() {
		return _storageAttribute.inOwnerTable(getAttribute());
	}

	@Override
	public String getStorageAttribute(MetaObject table) {
		return _storageAttribute.inTable(table);
	}

	@Override
	public StructuredText getAttributeValue(TLObject tlObject, TLStructuredTypePart attribute) {
		StructuredText structuredText = new StructuredText();

		setImages(tlObject, structuredText);
		setSourceCode(structuredText, getSourceCode(tlObject, attribute));

		return structuredText;
	}

	private void setImages(TLObject tlObject, StructuredText structuredText) {
		for (KnowledgeItem object : fetchImages(tlObject)) {
			String filename = getFileName(object);
			String contentType = getContentType(object);
			BinaryData data = getData(object, filename, contentType);

			structuredText.addImage(filename, data);
		}
	}

	@Override
	protected void internalSetAttributeValue(TLObject object, TLStructuredTypePart attribute, Object value) {
		// The collection is copied to avoid ConcurrentModificationExceptions.
		Set<KnowledgeItem> cachedImages = set(fetchImages(object));

		StructuredText structuredText;
		if (value == null) {
			structuredText = null;
		} else if (value instanceof StructuredText) {
			structuredText = (StructuredText) value;
		} else if (value instanceof HTMLFragment fragment) {
			structuredText = toStructuredText(fragment);
		} else if (value instanceof CharSequence text) {
			structuredText = StructuredTextUtil.fromCommonMark(text);
		} else {
			throw new IllegalArgumentException(
				"Unsupported application type " + value.getClass().getName() + ". Allowed: " + COMPATIBLE_TYPES);
		}

		Map<String, BinaryData> images = getImagesNullSafe(structuredText);
		Set<String> filenames = images.keySet();
		updateImages(cachedImages, images);
		addImages(object, attribute, cachedImages, structuredText, filenames);
		removeImages(cachedImages, filenames);

		updateSourceCode(object, getSourceCodeNullSafe(structuredText));
	}

	private StructuredText toStructuredText(HTMLFragment fragment) {
		try (StringWriter stringOut = new StringWriter()) {
			try (TagWriter out = new TagWriter(stringOut)) {
				fragment.write(DefaultDisplayContext.getDisplayContext(), out);
			}
			String source = stringOut.toString();
			try {
				SafeHTML.getInstance().check(source);
			} catch (I18NException ex) {
				throw new TopLogicException(com.top_logic.layout.wysiwyg.ui.I18NConstants.UNSAFE_HTML_ERROR, ex);
			}
			return StructuredTextUtil.fromCodeWithInlinedImages(source);
		} catch (IOException ex) {
			throw new TopLogicException(I18NConstants.ERROR_CREATING_STRUCTURED_TEXT__INPUT.fill(fragment), ex);
		}
	}

	private void setSourceCode(StructuredText structuredText, String sourceCode) {
		structuredText.setSourceCode(StringServices.nonNull(sourceCode));
	}

	private String getSourceCode(TLObject owner, TLStructuredTypePart attribute) {
		return (String) owner.tGetData(_storageAttribute.inObject(owner));
	}

	private void updateSourceCode(TLObject owner, String sourceCode) {
		// Do not store empty value.
		owner.tSetData(_storageAttribute.inObject(owner), StringServices.nonEmpty(sourceCode));
	}

	private void addImages(TLObject self, TLStructuredTypePart attribute, Set<KnowledgeItem> cachedImages,
			StructuredText structuredText, Set<String> filenames) {
		Set<String> possibleToBeAdded = new HashSet<>(filenames);
		Set<String> cachedFilenames = getFileNames(cachedImages);

		possibleToBeAdded.removeAll(cachedFilenames);
		addImages(self, attribute, structuredText, possibleToBeAdded);
	}


	private void addImages(TLObject self, TLStructuredTypePart attribute, StructuredText structuredText,
			Set<String> possibleToBeAdded) {
		for (String fileName : possibleToBeAdded) {
			BinaryData binaryData = structuredText.getImages().get(fileName);
			createImageItem(self, attribute, binaryData, fileName);
		}
	}

	@Override
	protected Collection<? extends Class<?>> getApplicationValueTypes() {
		return COMPATIBLE_TYPES;
	}

	@Override
	protected String getImagesTableName() {
		return HTML_ATTRIBUTE_STORAGE;
	}

	@Override
	public boolean isEmpty(Object value) {
		if (value instanceof StructuredText) {
			return StringServices.isEmpty(((StructuredText) value).getSourceCode());
		}
		return super.isEmpty(value);
	}

	@Override
	public List<? extends AssociationStorageDescriptor> getStorageDescriptors() {
		return _storageDescriptors;
	}

	/**
	 * Registers the locators of the source code column and of the table storing the images.
	 */
	@Override
	public void addChangeLocators(TLStructuredTypePart attribute,
			BiConsumer<? super MetaObject, ? super ChangeLocator> locators) {
		ColumnStorage.super.addChangeLocators(attribute, locators);
		super.addChangeLocators(attribute, locators);
	}

	@Override
	public boolean canDetectValueChanges() {
		return true;
	}

}
