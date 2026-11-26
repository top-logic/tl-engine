CKEDITOR.plugins.add('tlobjectlink', {
	requires: 'widget',
	icons: 'tlobjectlink',
	init: function(editor) {
		editor.addCommand('tlobjectlink', {
			exec: function(editor) {
				var name = editor.name;
				var id = name.substring(0, name.indexOf("-content"));
				var bookmarks = editor.getSelection().createBookmarks();
				editor.element.setCustomData('bookmarks', bookmarks);
				
				services.ajax.execute('dispatchControlCommand', {controlCommand: 'createTLObjectLink', controlID: id});
			}
		});
		
		// Add shortcut with ALT+SHIFT+T
		editor.setKeystroke( CKEDITOR.ALT + CKEDITOR.SHIFT + 84, 'tlobjectlink' );
		
		editor.ui.addButton('TLObjectLink', {
			label: 'TL Object Link',
			command: 'tlobjectlink',
			toolbar: 'link'
		});

		// The placeholder of an object link whose object the reader may not see, as the server
		// sends it: <span data-masked="token">*****</span>. It stands for the link as a whole: it is
		// deleted as a whole and its text cannot be edited. It is written back unchanged, so that
		// the server finds the link by its token; where the placeholder is gone, the link is gone.
		// As a widget, the placeholder is also allowed by the content filter, which would otherwise
		// drop the token.
		editor.widgets.add('maskedobjectlink', {
			inline: true,
			allowedContent: 'span[!data-masked]',
			requiredContent: 'span[data-masked]',
			upcast: function(element) {
				return element.name == 'span' && element.attributes['data-masked'] !== undefined;
			}
		});
	}
});