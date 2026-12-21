"use strict";
// Sorts a table by the column whose header is clicked, and filters the rows of the tables of class "filter".
(function () {
	const SELECT_COLUMNS = ["Area", "Kind", "Usage", "Category", "Classification", "Change"];
	const collator = new Intl.Collator("en", { numeric: true, sensitivity: "base" });

	function sort(table, header, column) {
		const ascending = header.getAttribute("aria-sort") !== "ascending";
		for (const other of header.parentNode.children) {
			other.removeAttribute("aria-sort");
		}
		header.setAttribute("aria-sort", ascending ? "ascending" : "descending");
		const body = table.tBodies[0];
		const rows = Array.from(body.rows, row => [row.cells[column].textContent, row]);
		rows.sort((a, b) => (ascending ? 1 : -1) * collator.compare(a[0], b[0]));
		body.append(...rows.map(entry => entry[1]));
	}

	function addFilters(table, headers) {
		const rows = Array.from(table.tBodies[0].rows);
		const bar = document.createElement("div");
		bar.className = "filters";
		const search = document.createElement("input");
		search.type = "search";
		search.placeholder = "Filter";
		search.setAttribute("aria-label", "Filter");
		const count = document.createElement("span");
		const selects = [];

		function apply() {
			const words = search.value.toLowerCase().split(/\s+/).filter(word => word);
			let visible = 0;
			for (const row of rows) {
				const text = words.length ? row.textContent.toLowerCase() : "";
				const match = words.every(word => text.includes(word))
					&& selects.every(([select, column]) => !select.value || row.cells[column].textContent === select.value);
				row.hidden = !match;
				visible += match ? 1 : 0;
			}
			count.textContent = visible + " of " + rows.length;
		}

		bar.append(search);
		headers.forEach((header, column) => {
			if (!SELECT_COLUMNS.includes(header.textContent)) {
				return;
			}
			const values = Array.from(new Set(rows.map(row => row.cells[column].textContent))).filter(value => value);
			const select = document.createElement("select");
			select.setAttribute("aria-label", header.textContent);
			select.add(new Option(header.textContent + ": all", ""));
			values.sort(collator.compare).forEach(value => select.add(new Option(value, value)));
			select.addEventListener("change", apply);
			selects.push([select, column]);
			bar.append(select);
		});
		search.addEventListener("input", apply);
		bar.append(count);
		table.before(bar);
		apply();
	}

	for (const table of document.querySelectorAll("table.filter")) {
		const headers = Array.from(table.tHead.rows[0].cells);
		headers.forEach((header, column) => {
			header.classList.add("sortable");
			header.addEventListener("click", () => sort(table, header, column));
		});
		addFilters(table, headers);
	}
})();
