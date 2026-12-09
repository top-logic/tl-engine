/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;

import com.top_logic.ai.chat.layout.ChatProcessor;
import com.top_logic.ai.core.tools.perception.Modality;
import com.top_logic.ai.core.tools.perception.ModelPerception;
import com.top_logic.basic.util.ResKey;

/**
 * Which files the model of a run of the framework's own agent reads.
 *
 * <p>
 * {@link ModelPerception} is the rule: a file is refused only for a model that is known not to
 * read its kind. A model nothing is known about takes every file, and its provider answers.
 * </p>
 */
public final class ModelAttachments {

	private ModelAttachments() {
		// Static helper.
	}

	/**
	 * Why a message to the given model carries no file at all.
	 *
	 * @param model
	 *        The model of the run, <code>null</code> for an unknown one.
	 * @return The reason, or <code>null</code> when the model takes images or PDF documents, or
	 *         nothing is known about it.
	 */
	public static ResKey refusal(String model) {
		ModelPerception perception = ModelPerception.forModel(model);
		return perception == null ? null : refusal(perception);
	}

	/**
	 * Why a message with the given files is not sent to the given model.
	 *
	 * @param model
	 *        The model of the run, <code>null</code> for an unknown one.
	 * @param files
	 *        The files of the message.
	 * @return The reason of the refusal of the first file the model does not read, or
	 *         <code>null</code> when it reads them all. A file the model is only told about in text
	 *         ({@link ChatProcessor#modalityOf}) is never refused.
	 */
	public static ResKey refusal(String model, List<ChatAttachments.Entry> files) {
		ModelPerception perception = ModelPerception.forModel(model);
		return perception == null ? null : refusal(perception, files);
	}

	static ResKey refusal(ModelPerception perception) {
		if (reads(perception, Modality.IMAGE) || reads(perception, Modality.PDF)) {
			return null;
		}
		return I18NConstants.ERROR_MODEL_TAKES_NO_ATTACHMENTS__MODEL.fill(perception.model());
	}

	static ResKey refusal(ModelPerception perception, List<ChatAttachments.Entry> files) {
		for (ChatAttachments.Entry file : files) {
			Modality modality = ChatProcessor.modalityOf(file.attachment());
			if (modality == null || reads(perception, modality)) {
				continue;
			}
			ResKey none = refusal(perception);
			if (none != null) {
				return none;
			}
			return (modality == Modality.IMAGE
				? I18NConstants.ERROR_MODEL_TAKES_NO_IMAGES__MODEL
				: I18NConstants.ERROR_MODEL_TAKES_NO_PDF__MODEL).fill(perception.model());
		}
		return null;
	}

	private static boolean reads(ModelPerception perception, Modality modality) {
		return perception.support(modality).permitted();
	}

}
