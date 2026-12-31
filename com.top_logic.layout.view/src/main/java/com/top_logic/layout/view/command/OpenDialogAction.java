/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.overlay.ContextMenuTargetSink;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewBindings;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewElement;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.ViewRef;
import com.top_logic.layout.view.ViewRefFormat;
import com.top_logic.layout.view.channel.ChannelBindingConfig;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ObservingChannels;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.OuterEdit;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.layout.view.navigation.DialogRevealer;
import com.top_logic.layout.view.navigation.RevealPath;
import com.top_logic.layout.view.navigation.RevealRegistry;

/**
 * {@link ViewAction} that opens a modal dialog.
 *
 * <p>
 * The action's input is injected into a named dialog channel ({@link Config#getBindInputTo()},
 * default: {@code "model"}). Additional parent channels can be shared via live bindings.
 * </p>
 *
 * <p>
 * When a form bound to one of the shared parent channels holds unsaved changes, the user is asked
 * what to do with them <em>before</em> the dialog opens: the dialog's own commands write those
 * channels, so asking only then would force the user to sacrifice either the changes or everything
 * just entered into the dialog. Declining the question aborts the chain and the dialog stays
 * closed.
 * </p>
 *
 * <p>
 * This action contains the core dialog-opening logic. {@link OpenDialogCommand} extends this with
 * command presentation options (label, image, executability).
 * </p>
 */
@InApp
public class OpenDialogAction extends InterruptibleViewAction {

	/**
	 * Configuration for {@link OpenDialogAction}.
	 */
	@TagName("open-dialog")
	@TypeIcon("css:bi bi-window-plus")
	public interface Config extends PolymorphicConfiguration<OpenDialogAction>, WithValueArgument {

		@Override
		@ClassDefault(OpenDialogAction.class)
		Class<? extends OpenDialogAction> getImplementationClass();

		/**
		 * Path to the dialog view file, relative to {@code /WEB-INF/views/}.
		 */
		@Name("dialog-view")
		@Mandatory
		@Format(ViewRefFormat.class)
		ViewRef getDialogView();

		/** Default value of {@link #getCloseOnBackdrop()}. */
		boolean CLOSE_ON_BACKDROP_DEFAULT = false;

		/**
		 * Whether clicking the backdrop closes the dialog.
		 */
		@Name("close-on-backdrop")
		@BooleanDefault(CLOSE_ON_BACKDROP_DEFAULT)
		boolean getCloseOnBackdrop();

		/**
		 * Dialog channel name to receive the action's input object.
		 *
		 * <p>
		 * Defaults to {@value OpenDialogAction#DEFAULT_INPUT_CHANNEL} if not specified. A channel
		 * named here must be declared by the dialog view, like a channel of the
		 * {@link #getBindings() bindings}. A dialog view that does not declare the default channel
		 * ignores the input.
		 * </p>
		 */
		@Name("bind-input-to")
		@Nullable
		String getBindInputTo();

		/**
		 * Channel bindings from the parent scope to the dialog.
		 */
		@Name("bindings")
		@DefaultContainer
		List<ChannelBindingConfig> getBindings();
	}

	/**
	 * Personalization path segment below which the elements of a dialog store their state, followed
	 * by the reference of the dialog's view.
	 *
	 * @see ViewContext#getPersonalizationKey()
	 */
	private static final String DIALOG_SEGMENT = "dialog";

	/**
	 * The dialog channel receiving the input of the action, if {@link Config#getBindInputTo()} is
	 * not specified.
	 */
	public static final String DEFAULT_INPUT_CHANNEL = "model";

	private final String _dialogViewPath;

	private final boolean _closeOnBackdrop;

	private final String _bindInputTo;

	/**
	 * Whether the dialog view must declare {@link #_bindInputTo}: the channel is named explicitly.
	 */
	private final boolean _checkInputChannel;

	private final List<ChannelBindingConfig> _bindings;

	/**
	 * Creates a new {@link OpenDialogAction} from configuration.
	 */
	@CalledByReflection
	public OpenDialogAction(InstantiationContext context, Config config) {
		this(config.getDialogView(), config.getCloseOnBackdrop(), config.getBindInputTo(),
			config.getBindings());
	}

	/**
	 * Creates a new {@link OpenDialogAction} with explicit parameters.
	 */
	public OpenDialogAction(ViewRef dialogView, boolean closeOnBackdrop, String bindInputTo,
			List<ChannelBindingConfig> bindings) {
		_dialogViewPath = dialogView.fullPath();
		_closeOnBackdrop = closeOnBackdrop;
		_checkInputChannel = bindInputTo != null;
		_bindInputTo = _checkInputChannel ? bindInputTo : DEFAULT_INPUT_CHANNEL;
		_bindings = bindings != null ? bindings : Collections.emptyList();
	}

	@Override
	public void execute(ReactContext context, Object input, Continuation continuation) {
		List<StateHandler> dirtyHandlers = dirtyHandlers(context);
		DialogManager dialogManager = context.getDialogManager();
		if (dirtyHandlers.isEmpty() || dialogManager == null) {
			continuation.resume(open(context, input));
			return;
		}

		// A form bound to one of the shared channels holds unsaved changes that opening this
		// dialog is going to discard. Ask now - after the user filled in the dialog, the only
		// answers left would be to lose one input or the other.
		DirtyConfirmDialogControl.openDialog(context, dialogManager, dirtyHandlers,
			() -> continuation.resume(open(context, input)),
			() -> continuation.abort());
	}

	/**
	 * The unsaved changes that opening this dialog would put at risk: those of the forms bound to
	 * the parent channels this dialog shares, and which its commands therefore may overwrite.
	 */
	private List<StateHandler> dirtyHandlers(ReactContext context) {
		if (!(context instanceof ViewContext viewContext)) {
			return List.of();
		}
		List<StateHandler> dirtyHandlers = new ArrayList<>();
		for (ChannelBindingConfig binding : _bindings) {
			if (!viewContext.hasChannel(binding.getTo())) {
				continue;
			}
			for (StateHandler handler : viewContext.resolveChannel(binding.getTo()).dirtyHandlers()) {
				if (!dirtyHandlers.contains(handler)) {
					dirtyHandlers.add(handler);
				}
			}
		}
		return dirtyHandlers;
	}

	private Object open(ReactContext context, Object input) {
		// Inject the chain's input into the configured dialog channel.
		Map<String, ?> channelValues =
			input != null ? Collections.singletonMap(_bindInputTo, input) : Collections.emptyMap();
		Set<String> declaredChannels = _checkInputChannel ? Set.of(_bindInputTo) : Set.of();
		openDialog(context, _dialogViewPath, _closeOnBackdrop, channelValues, declaredChannels, _bindings,
			DialogSize.OF_WINDOW, result -> {
				// Dialog closed.
			});
		return input;
	}

	/**
	 * Opens a modal dialog loading the given view, seeding it with the given channel values and live
	 * bindings inherited from the parent context.
	 *
	 * <p>
	 * This is the reusable core of {@link OpenDialogAction}; it is also used to chain follow-up
	 * dialogs from Java {@link ViewAction}s (e.g. the forced change-password step of the login
	 * flow) where more than one named channel must be transferred to the dialog.
	 * </p>
	 *
	 * @param context
	 *        The current context; must provide a {@link DialogManager} (otherwise this is a no-op).
	 * @param dialogViewPath
	 *        The full view path (including {@link ViewLoader#VIEW_BASE_PATH}).
	 * @param closeOnBackdrop
	 *        Whether clicking the backdrop closes the dialog.
	 * @param channelValues
	 *        Channel name to value; each entry is registered as a fresh channel on the dialog
	 *        context, carrying the given value.
	 * @param bindings
	 *        Live bindings inherited from the parent context (may be empty).
	 * @return Handle closing the opened dialog, or {@code null} if no dialog could be opened.
	 */
	public static DialogHandle openDialog(ReactContext context, String dialogViewPath, boolean closeOnBackdrop,
			Map<String, ?> channelValues, List<ChannelBindingConfig> bindings) {
		return openDialog(context, dialogViewPath, closeOnBackdrop, channelValues, bindings, result -> {
			// Dialog closed.
		});
	}

	/**
	 * Opens a modal dialog like
	 * {@link #openDialog(ReactContext, String, boolean, Map, List)}, informing the given handler when
	 * it closes.
	 *
	 * @param context
	 *        The current context; must provide a {@link DialogManager} (otherwise this is a no-op).
	 * @param dialogViewPath
	 *        The full view path (including {@link ViewLoader#VIEW_BASE_PATH}).
	 * @param closeOnBackdrop
	 *        Whether clicking the backdrop closes the dialog.
	 * @param channelValues
	 *        Channel name to value, see {@link #openDialog(ReactContext, String, boolean, Map, List)}.
	 * @param bindings
	 *        Live bindings inherited from the parent context (may be empty).
	 * @param onClose
	 *        Called with the result of the dialog when it closes, however it closes.
	 * @return Handle closing the opened dialog, or {@code null} if no dialog could be opened.
	 */
	public static DialogHandle openDialog(ReactContext context, String dialogViewPath, boolean closeOnBackdrop,
			Map<String, ?> channelValues, List<ChannelBindingConfig> bindings, DialogResultHandler<Void> onClose) {
		return openDialog(context, dialogViewPath, closeOnBackdrop, channelValues, bindings, DialogSize.OF_WINDOW,
			onClose);
	}

	/**
	 * Opens a modal dialog like
	 * {@link #openDialog(ReactContext, String, boolean, Map, List, DialogResultHandler)}, in a window
	 * of the given size.
	 *
	 * @param size
	 *        The size of the window, {@link DialogSize#OF_WINDOW} for the one its view configures.
	 */
	public static DialogHandle openDialog(ReactContext context, String dialogViewPath, boolean closeOnBackdrop,
			Map<String, ?> channelValues, List<ChannelBindingConfig> bindings, DialogSize size,
			DialogResultHandler<Void> onClose) {
		return openDialog(context, dialogViewPath, closeOnBackdrop, channelValues, Set.of(), bindings, size, onClose);
	}

	/**
	 * Opens a modal dialog like
	 * {@link #openDialog(ReactContext, String, boolean, Map, List, DialogSize, DialogResultHandler)}, checking
	 * that the dialog view declares the given channels besides the bound ones.
	 *
	 * @param declaredChannels
	 *        Names of channels the dialog view must declare in addition to the channels of the
	 *        bindings, e.g. the channel of a value named explicitly by the configuration. A view not
	 *        declaring one of the bound or given channels fails like a view that cannot be loaded,
	 *        see {@link ViewBindings#checkDeclared(ViewElement, String, java.util.Collection)}.
	 */
	private static DialogHandle openDialog(ReactContext context, String dialogViewPath, boolean closeOnBackdrop,
			Map<String, ?> channelValues, Set<String> declaredChannels, List<ChannelBindingConfig> bindings,
			DialogSize size, DialogResultHandler<Void> onClose) {
		DialogManager mgr = context.getDialogManager();
		if (mgr == null) {
			return null;
		}

		Set<String> boundChannels = ViewBindings.boundChannels(bindings);
		boundChannels.addAll(declaredChannels);
		ViewElement dialogView;
		try {
			dialogView = ViewLoader.getOrLoadView(dialogViewPath);
			ViewBindings.checkDeclared(dialogView, dialogViewPath, boundChannels);
		} catch (ConfigurationException ex) {
			throw new RuntimeException("Failed to load dialog view: " + dialogViewPath, ex);
		}

		// Each dialog view personalizes its elements under a path of its own, so that the state one
		// dialog stores (e.g. its window size) is neither shared with other dialogs nor with the
		// view the dialog was opened from.
		ViewContext dialogContext = new DefaultViewContext(context)
			.childContext(DIALOG_SEGMENT)
			.childContext(ViewLoader.viewRef(dialogViewPath));

		// The dialog is no part of the region of a context menu around the place it is opened from.
		dialogContext = dialogContext.withScope(ContextMenuTargetSink.class, null);

		// It lies over the window, not in the element that gives the opener a display class of its own.
		dialogContext = dialogContext.withScope(DisplayClassModel.class, null);

		// A dialog is displayed on top of everything, so its content sits one step below whatever
		// opened it - a step no configured container accounts for.
		RevealPath opener = context instanceof ViewContext parent ? RevealPath.of(parent) : RevealPath.ROOT;
		dialogContext = dialogContext.withScope(RevealPath.class,
			opener.append(null, ViewLoader.viewRef(dialogViewPath)));

		// A form in the dialog displaying an object that is edited where the dialog is opened from edits
		// it as a part of that edit.
		dialogContext = dialogContext.withScope(OuterEdit.class, OuterEdit.of(context));

		// Established before the dialog's content is built, so that every command inside the dialog
		// is counted here while an action holds its chain.
		SuspendedCommands suspended = new SuspendedCommands();
		dialogContext = dialogContext.withScope(SuspendedCommands.class, suspended);
		DialogScope dialogScope = new DialogScope(size);
		dialogContext = dialogContext.withScope(DialogScope.class, dialogScope);

		if (context instanceof ViewContext) {
			ViewContext parentViewContext = (ViewContext) context;
			ErrorSink parentErrorSink = parentViewContext.getErrorSink();
			if (parentErrorSink != null) {
				dialogContext = dialogContext.withErrorSink(parentErrorSink);
			}

			for (ChannelBindingConfig binding : bindings) {
				if (!parentViewContext.hasChannel(binding.getTo())) {
					Logger.warn("Channel '" + binding.getTo() + "' not found in parent context, skipping.",
						OpenDialogAction.class);
					continue;
				}
				ViewChannel parentChannel = parentViewContext.resolveChannel(binding.getTo());
				dialogContext.registerChannel(binding.getChannel(), parentChannel);
			}
		}

		// Seed the dialog with the requested channel values.
		List<ViewChannel> parameterChannels = new ArrayList<>();
		for (Map.Entry<String, ?> entry : channelValues.entrySet()) {
			DefaultViewChannel channel = new DefaultViewChannel(entry.getKey());
			channel.set(entry.getValue());
			dialogContext.registerChannel(entry.getKey(), channel);
			parameterChannels.add(channel);
		}

		ReactControl dialogControl = ViewUnitControl.forView(dialogContext, dialogViewPath, dialogView, boundChannels);

		// The parameters are the dialog's own channels and outlive a reload of its view; the bound
		// channels of the opener are observed while the opener is displayed.
		ObservingChannels.observeWhileDisplayed(dialogControl, parameterChannels, dialogContext);

		// The dialog's own scope of unsaved changes: leaving the page the dialog is shown on asks
		// about them.
		DialogHandle handle =
			mgr.openDialog(closeOnBackdrop, dialogControl, dialogContext.getDirtyChannel(), onClose);

		if (handle != null) {
			dialogScope.opened(dialogControl, handle);

			// A dialog whose command is still running has nothing to show the work in once it is
			// gone, and no way to stop it: it stays until the command has settled.
			handle.setClosable(!suspended.hasSuspended());
			dialogControl.addCleanupAction(
				suspended.observe(() -> handle.setClosable(!suspended.hasSuspended())));
		}

		RevealRegistry registry = dialogContext.getRevealRegistry();
		if (registry != null) {
			dialogControl.addCleanupAction(
				registry.registerContainer(null, opener, new DialogRevealer(mgr, handle)));
		}

		return handle;
	}

	/**
	 * Opens a dialog.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
