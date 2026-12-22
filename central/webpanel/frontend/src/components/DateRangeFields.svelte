<script lang="ts">
  import FilterField from "./FilterField.svelte";

  let { idPrefix, range, startDate, endDate, onChange } = $props<{
    idPrefix: string;
    range: string;
    startDate: string;
    endDate: string;
    onChange: (filters: { range: string; startDate: string; endDate: string }) => void;
  }>();
  const today = new Date().toISOString().slice(0, 10);

  function changeRange(event: Event) {
    const selectedRange = (event.currentTarget as HTMLSelectElement).value;
    let selectedStartDate = startDate;
    let selectedEndDate = endDate;
    if (selectedRange === "custom") {
      if (!selectedStartDate) {
        selectedStartDate = new Date(Date.now() - 6 * 24 * 60 * 60 * 1000).toISOString().slice(0, 10);
      }
      if (!selectedEndDate) selectedEndDate = today;
    }
    onChange({ range: selectedRange, startDate: selectedStartDate, endDate: selectedEndDate });
  }
</script>

<FilterField label="Date range" fieldId={`${idPrefix}-range`}>
  <select id={`${idPrefix}-range`} name="range" value={range} onchange={changeRange}>
    <option value="all">All time</option>
    <option value="24h">Last 24 hours</option>
    <option value="7d">Last 7 days</option>
    <option value="30d">Last 30 days</option>
    <option value="90d">Last 90 days</option>
    <option value="custom">Custom dates</option>
  </select>
</FilterField>
<FilterField label="Start date (UTC)" fieldId={`${idPrefix}-start-date`} containerId={`${idPrefix}-start-date-field`} hidden={range !== "custom"}>
  <input id={`${idPrefix}-start-date`} name="startDate" type="date" value={startDate} max={today}
         required={range === "custom"} onchange={(event) => onChange({ range, startDate: (event.currentTarget as HTMLInputElement).value, endDate })}>
</FilterField>
<FilterField label="End date (UTC)" fieldId={`${idPrefix}-end-date`} containerId={`${idPrefix}-end-date-field`} hidden={range !== "custom"}>
  <input id={`${idPrefix}-end-date`} name="endDate" type="date" value={endDate} min={startDate} max={today}
         required={range === "custom"} onchange={(event) => onChange({ range, startDate, endDate: (event.currentTarget as HTMLInputElement).value })}>
</FilterField>