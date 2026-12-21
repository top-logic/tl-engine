/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

/*
 * Boots the React view layer inside a classic LayoutServlet page, for ReactViewComponent.
 *
 * Temporary workaround for the classic-UI bridge (E1, E3, E6 in tl-chat-classic/CLAUDE.md): the
 * engine offers no way to load the React client resources into a classic page, its React
 * stylesheets and the classic theme have no style boundary between them, and the classic key
 * handling takes the keys of the React controls. Remove this file when the engine loads React
 * resources into classic pages itself, scopes both stylesheets and separates the key handling, or
 * when the classic UI is gone.
 *
 * What it does, once per page:
 *
 * 1. Imports the module scripts the server rendered into the page's head markup (ClientResources),
 *    in their order, then mounts the React controls present. Their import map entries already
 *    stand in the classic page's own import map (ReactImportMapContribution): Firefox ignores an
 *    import map added by script to a page that has one or has loaded a module script (#30508).
 * 2. Loads every stylesheet of that markup as a constructable sheet wrapped in
 *    "@layer tl-react { @scope (host, portal) { ... } }", so that no React rule reaches a classic
 *    element. A sheet the React page imports into a cascade layer ("@import url(...) layer(tl)")
 *    is fetched and nested as that layer inside tl-react, since a constructable sheet ignores
 *    @import; the engine's sheets thereby rank below the unlayered ones, as on a React page.
 *    Inside the scope ":root" means the scope root and "html"/"body" mean the host, which
 *    is where the React page's document-level rules belong when the document is not theirs. Both are
 *    written with ":scope", and a rule keyed on a theme attribute ("[data-theme=dark]") gets a
 *    ":scope" variant: the host carries those attributes, and a selector without ":scope" never
 *    matches the scope root.
 *    @font-face, @keyframes, the page's layer order statement and the like cannot stand in @scope
 *    and are kept beside it.
 * 3. Adds one unlayered reset that reverts, inside the scope, every declaration of the unlayered
 *    (classic) stylesheets back to the React layer - so "button:focus" and similar rules of the
 *    classic theme no longer recolour React controls.
 * 4. Routes the keys of the React elements to the bridge's keyboard dispatcher, past the classic
 *    page's key handler (routeReactKeys).
 * 5. Marks the elements React portals into <body> (tooltips, popups) as scope roots, since they
 *    are rendered outside the host. A rule of the React layer also matches with its first compound
 *    on such a root (portalRootItem): the root is the popup's own surface (".tl-menu", ".tl-popover").
 */
(function() {
	if (window.TLReactHost) {
		return;
	}

	var HOST = 'tlReactHost';
	var PORTAL = 'tlReactPortal';
	var SCOPE = '@scope (.' + HOST + ', .' + PORTAL + ')';

	/** Copied from the host to a portal root, so that the scoped theme tokens apply there too. */
	var THEME_ATTRIBUTES = ['data-theme', 'data-tl-mode', 'data-tl-density'];

	/**
	 * Cuts the inheritance from the classic page at the scope roots. In a layer of its own, nested in
	 * the React layer before every other one: a declaration that stands in the React layer directly
	 * would outrank every layer nested in it ("tl", "mui"), where the engine's stylesheets are - the
	 * surface of a popup (".tl-popover" on its portal root) kept no background, shadow or width.
	 */
	var BASE_CSS = '@layer tl-react { @layer host-base { :where(.' + HOST + ', .' + PORTAL + ')'
		+ ' { all: initial; display: block; font-size: medium; } } }';

	/**
	 * Gives every element in the scope the value of the React layer for every property, whatever an
	 * unlayered (classic) rule says. The id selector that never matches raises the specificity above
	 * any classic rule built from classes and elements.
	 */
	var RESET_CSS = SCOPE + ' {'
		+ ' :scope:not(#\\#), :not(#\\#), :not(#\\#)::before, :not(#\\#)::after,'
		+ ' :not(#\\#)::placeholder, :not(#\\#)::marker { all: revert-layer; }'
		+ ' }';

	/** Rules that cannot be nested in @scope; they are kept in the layer beside it. */
	function isHoisted(rule) {
		return rule instanceof CSSFontFaceRule
			|| rule instanceof CSSKeyframesRule
			|| (window.CSSPropertyRule && rule instanceof CSSPropertyRule)
			|| (window.CSSCounterStyleRule && rule instanceof CSSCounterStyleRule)
			|| (window.CSSFontFeatureValuesRule && rule instanceof CSSFontFeatureValuesRule)
			|| (window.CSSFontPaletteValuesRule && rule instanceof CSSFontPaletteValuesRule)
			|| (window.CSSLayerStatementRule && rule instanceof CSSLayerStatementRule);
	}

	/**
	 * A selector that starts with one of the theme attributes. A React page sets them on <html>; in a
	 * classic page they stand on the host, the scoping root - and a selector inside @scope that names
	 * no :scope matches descendants of the root only, never the root itself. Without a :scope variant
	 * the dark theme's tokens ("[data-theme=dark] {...}") would never reach the host (#649).
	 */
	var THEME_SELECTOR = /^\[data-(theme|tl-mode|tl-density)\b/;

	/** The items of a selector list, split at the commas that are not inside a () or a []. */
	function selectorItems(selector) {
		var items = [];
		var depth = 0;
		var start = 0;
		for (var i = 0; i < selector.length; i++) {
			var c = selector.charAt(i);
			if (c === '(' || c === '[') {
				depth++;
			} else if (c === ')' || c === ']') {
				depth--;
			} else if (c === ',' && depth === 0) {
				items.push(selector.substring(start, i).trim());
				start = i + 1;
			}
		}
		items.push(selector.substring(start).trim());
		return items;
	}

	/**
	 * The variant of a selector item whose first compound selector is a portal root.
	 *
	 * Inside @scope a selector that names no :scope matches below the scope root only, every compound
	 * of it. A popup React portals into <body> is a scope root of its own (markPortal), so without this
	 * variant ".tl-menu" or ".tl-menu > li" would never apply where the popup's own surface is the
	 * ".tl-menu": the menu would draw its rows but no surface. The variant marks the first compound
	 * as the root (":where(:scope.tlReactPortal):is(...)"), keeping the specificity of the item; the
	 * rest stays below the root. A pseudo-element ending an item of one compound stands after the
	 * ":is()", which takes none. Host roots get no variant: a host is an element of the classic page,
	 * not one the React rules describe.
	 *
	 * Returns null for an item that names the scope root already or is relative to a parent rule ("&").
	 */
	function portalRootItem(item) {
		if (item.indexOf(':scope') >= 0 || item.indexOf('&') >= 0) {
			return null;
		}
		var end = firstCompoundEnd(item);
		var first = item.substring(0, end);
		var rest = item.substring(end);
		var pseudo = pseudoElementStart(first);
		if (pseudo >= 0) {
			rest = first.substring(pseudo) + rest;
			first = first.substring(0, pseudo);
		}
		return ':where(:scope.' + PORTAL + ')' + (first === '' ? '' : ':is(' + first + ')') + rest;
	}

	/** The end of the first compound selector of an item: its first combinator outside () and []. */
	function firstCompoundEnd(item) {
		var depth = 0;
		for (var i = 0; i < item.length; i++) {
			var c = item.charAt(i);
			if (c === '(' || c === '[') {
				depth++;
			} else if (c === ')' || c === ']') {
				depth--;
			} else if (depth === 0 && (c === ' ' || c === '>' || c === '+' || c === '~')) {
				return i;
			}
		}
		return item.length;
	}

	/** The position of the "::" of the pseudo-element at the end of a selector item, -1 for none. */
	function pseudoElementStart(item) {
		var depth = 0;
		for (var i = 0; i < item.length - 1; i++) {
			var c = item.charAt(i);
			if (c === '(' || c === '[') {
				depth++;
			} else if (c === ')' || c === ']') {
				depth--;
			} else if (depth === 0 && c === ':' && item.charAt(i + 1) === ':') {
				return i;
			}
		}
		return -1;
	}

	/**
	 * The selector a document-level React rule has in the scope.
	 *
	 * "html" and "body" become the host as scope root, ":scope.tlReactHost": a selector naming the
	 * host without ":scope" would again match hosts below the root only, and the page background, text
	 * colour and font of a React page's body would never reach the host (#649). Portal roots keep
	 * none of them - a portal is a popup, not a page.
	 */
	function scopedSelector(selector) {
		var scoped = selector
			.replace(/:root\b/g, ':scope')
			.replace(/(^|[\s,>+~(])(html|body)(?=$|[\s,.:#\[>+~)])/g, '$1:scope.' + HOST);
		var result = [];
		selectorItems(scoped).forEach(function(item) {
			if (THEME_SELECTOR.test(item)) {
				// The theme attributes stand on the scope roots, the host and every portal root.
				result.push(':scope' + item);
				result.push(item);
				return;
			}
			result.push(item);
			var rootItem = portalRootItem(item);
			if (rootItem) {
				result.push(rootItem);
			}
		});
		return result.join(', ');
	}

	/**
	 * Rewrites the selectors of the style rules in the given list and in the group rules (@media,
	 * @supports, @layer, @scope) in it. A rule nested in a style rule is relative to its parent ("&") and
	 * keeps its selector.
	 */
	function rewriteSelectors(rules) {
		for (var i = 0; i < rules.length; i++) {
			var rule = rules[i];
			if (rule instanceof CSSStyleRule) {
				var scoped = scopedSelector(rule.selectorText);
				if (scoped !== rule.selectorText) {
					rule.selectorText = scoped;
				}
			} else if (rule.cssRules) {
				rewriteSelectors(rule.cssRules);
			}
		}
	}

	/**
	 * A stylesheet the React page imports into a cascade layer: its <style> holds nothing but
	 * '@import url("...") layer(name);'. A constructable sheet ignores @import, so the bridge fetches
	 * the sheet itself.
	 */
	var LAYERED_IMPORT = /^\s*@import\s+url\(\s*(["']?)([^"')]+)\1\s*\)\s+layer\(\s*([\w-]+)\s*\)\s*;\s*$/;

	/**
	 * One stylesheet of the React layer, scoped to the hosts and portals.
	 *
	 * @param layer The cascade layer the React page puts the sheet into, or null for an unlayered
	 *        sheet. It becomes a layer nested in the React layer, so that the engine's layered
	 *        sheets rank below the unlayered ones here as they do on a React page.
	 */
	function scopedSheet(text, baseURL, layer) {
		var parsed = new CSSStyleSheet({ baseURL: baseURL });
		parsed.replaceSync(text);
		var hoisted = [];
		for (var i = 0; i < parsed.cssRules.length; i++) {
			var rule = parsed.cssRules[i];
			if (isHoisted(rule)) {
				hoisted.push(rule.cssText);
			}
		}
		var open = layer ? '@layer tl-react { @layer ' + layer + ' { ' : '@layer tl-react { ';
		var close = layer ? '\n} } }' : '\n} }';
		var sheet = new CSSStyleSheet({ baseURL: baseURL });
		// The scope holds the text as it was loaded, and its selectors are rewritten in the parsed
		// rules. The cssText of a rule is no substitute: for "padding: var(--a) var(--b);
		// padding-bottom: 0" it has no value for the other three sides.
		sheet.replaceSync(open + hoisted.join('\n') + '\n' + SCOPE + ' {\n' + text + close);
		rewriteSelectors(sheet.cssRules);
		return sheet;
	}

	function plainSheet(text) {
		var sheet = new CSSStyleSheet();
		sheet.replaceSync(text);
		return sheet;
	}

	/**
	 * The theme attributes of the first host, or null if there is none yet.
	 */
	function themeOf() {
		return document.querySelector('.' + HOST);
	}

	function markPortal(element) {
		element.classList.add(PORTAL);
		var host = themeOf();
		if (host) {
			THEME_ATTRIBUTES.forEach(function(name) {
				var value = host.getAttribute(name);
				if (value != null) {
					element.setAttribute(name, value);
				}
			});
		}
	}

	function isReactElement(element) {
		for (var key in element) {
			if (key.indexOf('__react') === 0) {
				return true;
			}
		}
		return element.id === 'tl-tooltip-host';
	}

	/**
	 * Marks the elements React adds directly to <body> - portals and the tooltip host - as scope
	 * roots.
	 *
	 * An element is marked as it is inserted: React inserts a portal with appendChild or insertBefore
	 * of its container, and its layout effects measure the element right after, before any observer
	 * runs (the menu takes its measured width as its least width - unscoped, that was the full width
	 * of the page). The observer marks what is added in another way, before the next paint.
	 */
	function observePortals() {
		var body = document.body;
		['appendChild', 'insertBefore'].forEach(function(name) {
			var insert = body[name];
			body[name] = function(node) {
				if (node && node.nodeType === 1 && !node.classList.contains(PORTAL) && isReactElement(node)) {
					markPortal(node);
				}
				return insert.apply(this, arguments);
			};
		});
		new MutationObserver(function(mutations) {
			mutations.forEach(function(mutation) {
				mutation.addedNodes.forEach(function(node) {
					if (node.nodeType === 1 && !node.classList.contains(PORTAL) && isReactElement(node)) {
						markPortal(node);
					}
				});
			});
		}).observe(document.body, { childList: true });
	}

	/**
	 * Whether an event comes from a host or a portal root. Read from the path the event took when it
	 * was dispatched, not from its target: React's own handler may have removed the target already (a
	 * menu that goes back to its first level renders the rows of that level in place of the page).
	 */
	function fromReact(event) {
		return event.composedPath().some(function(node) {
			return node.nodeType === 1 && (node.classList.contains(HOST) || node.classList.contains(PORTAL));
		});
	}

	/**
	 * Gives the keys of the React elements to the React key handling instead of the classic one.
	 *
	 * The classic page handles keys on the document (BAL.installKeyBindingHandler): Escape and Enter
	 * go to the window control on the server, and the handler cancels them and stops their
	 * propagation. The keyboard dispatcher of the React bridge listens on the document as well, after
	 * it, and stands down for a cancelled key - so Escape never closed a React menu or popover. This
	 * listener on <html> runs after React's own handlers (on the root containers: the host, <body>
	 * for a portal) and before both: a key from a host or a portal root goes to the dispatcher, as on
	 * a React page, and never to the classic handler.
	 */
	function routeReactKeys() {
		document.documentElement.addEventListener('keydown', function(event) {
			if (!fromReact(event)) {
				return;
			}
			event.stopPropagation();
			window.TLReact.dispatchKeydown(event);
		});
	}

	/**
	 * Loads the stylesheets of the head markup in their order and adopts them as one block.
	 */
	function loadStyles(nodes) {
		var loads = nodes.map(function(node) {
			var layer = null;
			var href;
			if (node.nodeName === 'STYLE') {
				var imported = LAYERED_IMPORT.exec(node.textContent);
				if (!imported) {
					return Promise.resolve(scopedSheet(node.textContent, document.baseURI, null));
				}
				href = new URL(imported[2], document.baseURI).href;
				layer = imported[3];
			} else {
				href = new URL(node.getAttribute('href'), document.baseURI).href;
			}
			return fetch(href, { credentials: 'same-origin' })
				.then(function(response) {
					if (!response.ok) {
						throw new Error('Failed to load ' + href + ': ' + response.status);
					}
					return response.text();
				})
				.then(function(text) {
					return scopedSheet(text, href, layer);
				});
		});
		return Promise.all(loads).then(function(sheets) {
			document.adoptedStyleSheets = document.adoptedStyleSheets
				.concat([plainSheet(BASE_CSS)])
				.concat(sheets)
				.concat([plainSheet(RESET_CSS)]);
		});
	}

	/** The entries of the import maps of the given script elements: specifier to absolute URL. */
	function importsOf(nodes) {
		var result = {};
		nodes.forEach(function(node) {
			if (node.getAttribute('type') !== 'importmap') {
				return;
			}
			var imports;
			try {
				imports = JSON.parse(node.textContent).imports || {};
			} catch (error) {
				console.error('[TLReactHost] Invalid import map.', error);
				return;
			}
			Object.keys(imports).forEach(function(specifier) {
				result[specifier] = new URL(imports[specifier], document.baseURI).href;
			});
		});
		return result;
	}

	/**
	 * Installs the import map of the head markup, unless the page's own import map has all its
	 * specifiers already.
	 *
	 * <p>
	 * The page's import map has them when ReactImportMapContribution is configured. Only then do the
	 * modules load in Firefox: it ignores an import map added to a page that has one already or has
	 * loaded a module script (#30508). Chromium merges a late import map, so the installation is
	 * kept as a fallback for a page whose head was not written by the JSFileCompiler.
	 * </p>
	 */
	function installImportMap(nodes, imports) {
		var present = importsOf(Array.prototype.slice.call(
			document.querySelectorAll('script[type="importmap"]')));
		var missing = Object.keys(imports).filter(function(specifier) {
			return !(specifier in present);
		});
		if (missing.length === 0) {
			return;
		}
		console.warn('[TLReactHost] The import map of the page lacks ' + missing.join(', ')
			+ '; adding an import map, which only Chromium-based browsers accept.');
		nodes.forEach(function(node) {
			if (node.getAttribute('type') === 'importmap') {
				var map = document.createElement('script');
				map.type = 'importmap';
				map.textContent = node.textContent;
				document.head.appendChild(map);
			}
		});
	}

	/**
	 * Imports the module scripts as one module graph, in their order.
	 *
	 * <p>
	 * One graph, because the bridge starts watching the page for React controls when it is
	 * evaluated, and the controls bundle registers the components only when it is evaluated: in one
	 * graph both happen in the same task, so the bridge never sees a control it has no component for.
	 * </p>
	 *
	 * <p>
	 * A module that has a specifier is imported by its specifier, not by its URL. The page's import
	 * map was written when the page was rendered, the head markup when the component was: should the
	 * content version in the URL of a module have changed in between, importing it by URL would load
	 * a second instance beside the one the other modules import by specifier.
	 * </p>
	 */
	function loadScripts(nodes) {
		var imports = importsOf(nodes);
		var specifierOf = {};
		Object.keys(imports).forEach(function(specifier) {
			specifierOf[imports[specifier]] = specifier;
		});
		installImportMap(nodes, imports);

		var modules = [];
		var classic = [];
		nodes.forEach(function(node) {
			var type = node.getAttribute('type');
			if (node.getAttribute('src') && (!type || type === 'text/javascript')) {
				classic.push(new URL(node.getAttribute('src'), document.baseURI).href);
			} else if (type === 'module' && node.getAttribute('src')) {
				var src = new URL(node.getAttribute('src'), document.baseURI).href;
				modules.push(specifierOf[src] || src);
			}
		});
		var graph = modules.map(function(module) {
			return 'import ' + JSON.stringify(module) + ';';
		}).join('\n');
		// Classic scripts first, as on a React page, where they come before the import map: a classic
		// script may have to be in place before the bridge opens its stream.
		return classic.reduce(function(previous, src) {
			return previous.then(function() {
				return loadClassicScript(src);
			});
		}, Promise.resolve()).then(function() {
			var url = URL.createObjectURL(new Blob([graph], { type: 'text/javascript' }));
			return import(url).finally(function() {
				URL.revokeObjectURL(url);
			});
		});
	}

	/** Loads a classic script once per page; resolves when it has run, or failed. */
	function loadClassicScript(src) {
		if (document.querySelector('script[data-tl-react-host="' + src + '"]')) {
			return Promise.resolve();
		}
		return new Promise(function(resolve) {
			var script = document.createElement('script');
			script.src = src;
			script.setAttribute('data-tl-react-host', src);
			script.onload = script.onerror = function() {
				resolve();
			};
			document.head.appendChild(script);
		});
	}

	var _state = null;

	window.TLReactHost = {
		/**
		 * Makes the React controls written into the page come alive.
		 *
		 * @param headMarkup The markup ClientResources and UIThemeService write into the <head> of a
		 *        React page. Read on the first call only.
		 */
		boot: function(headMarkup) {
			if (_state === 'booted') {
				window.TLReact.discoverAndMount();
				return;
			}
			if (_state === 'loading') {
				// The running boot mounts everything that is on the page when it completes.
				return;
			}
			_state = 'loading';
			observePortals();

			var template = document.createElement('template');
			template.innerHTML = headMarkup;
			var nodes = Array.prototype.slice.call(template.content.children);
			var styles = nodes.filter(function(node) {
				return node.nodeName === 'STYLE'
					|| (node.nodeName === 'LINK' && node.getAttribute('rel') === 'stylesheet');
			});
			var scripts = nodes.filter(function(node) {
				return node.nodeName === 'SCRIPT';
			});

			Promise.all([loadStyles(styles), loadScripts(scripts)])
				.then(function() {
					_state = 'booted';
					routeReactKeys();
					window.TLReact.discoverAndMount();
				})
				.catch(function(error) {
					_state = null;
					console.error('[TLReactHost] Failed to boot the React view layer.', error);
				});
		}
	};
})();
