function getCellSearchText(cell) {
  const searchValues = [cell.textContent, cell.title, cell.getAttribute("aria-label")];
  cell.querySelectorAll("input, select, textarea, button, time").forEach(control => {
    searchValues.push(control.value, control.title, control.getAttribute("aria-label"), control.getAttribute("placeholder"));
    if (control.tagName === "SELECT") {
      searchValues.push(Array.from(control.selectedOptions, option => `${option.textContent} ${option.value}`).join(" "));
    }
    if (control.tagName === "TIME") searchValues.push(control.dateTime);
  });
  return searchValues.filter(Boolean).join(" ").toLowerCase();
}

function getRowSearchText(row) {
  return Array.from(row.cells, getCellSearchText).join(" ");
}

function isEmptyStateRow(row) {
  return row.cells.length === 1 && row.cells[0].colSpan > 1;
}

function createNoResultsRow(table) {
  const row = document.createElement("tr");
  row.dataset.tableSearchEmpty = "true";
  const cell = document.createElement("td");
  cell.className = "muted";
  cell.colSpan = table.tHead?.rows[0]?.cells.length || 1;
  cell.textContent = "No matching rows.";
  row.append(cell);
  return row;
}

function filterTable(table, body, searchValue) {
  const query = searchValue.trim().toLowerCase();
  const rows = Array.from(body.rows);
  const dataRows = rows.filter(row => !row.classList.contains("draft-row")
    && !row.hasAttribute("data-table-search-empty") && !isEmptyStateRow(row));
  const emptyStateRows = rows.filter(isEmptyStateRow);
  const draftRows = rows.filter(row => row.classList.contains("draft-row"));
  let matchingRows = 0;
  const accountFilterId = body.dataset.accountFilterId;

  dataRows.forEach(row => {
    const accountMatches = !accountFilterId || row.dataset.accountId === accountFilterId;
    row.hidden = !accountMatches || (Boolean(query) && !getRowSearchText(row).includes(query));
    if (!row.hidden) matchingRows++;
  });
  emptyStateRows.forEach(row => row.hidden = matchingRows > 0
    || (Boolean(query) && dataRows.length > 0) || draftRows.length > 0);
  draftRows.forEach(row => row.hidden = false);

  let noResultsRow = body.querySelector("tr[data-table-search-empty]");
  if (query && dataRows.length > 0 && matchingRows === 0) {
    if (!noResultsRow) {
      noResultsRow = createNoResultsRow(table);
      body.append(noResultsRow);
    }
    noResultsRow.hidden = false;
  } else if (noResultsRow) {
    noResultsRow.remove();
  }
}

export function initializeTableSearch() {
  document.querySelectorAll("[data-table-search]").forEach(searchInput => {
    const target = document.querySelector(searchInput.dataset.tableSearch);
    const table = target?.closest("table");
    const body = target?.tagName === "TBODY" ? target : table?.tBodies[0];
    if (!table || !body) return;

    const updateFilter = () => filterTable(table, body, searchInput.value);
    searchInput.addEventListener("input", updateFilter);
    body.addEventListener("input", updateFilter);
    body.addEventListener("change", updateFilter);
    new MutationObserver(updateFilter).observe(body, { childList: true, characterData: true, subtree: true });
    updateFilter();
  });
}