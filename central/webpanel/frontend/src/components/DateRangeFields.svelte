<script lang="ts">
  import FilterField from "./FilterField.svelte";

  let { idPrefix } = $props<{ idPrefix: string }>();
</script>

<FilterField label="Date range" fieldId={`${idPrefix}-range`}>
  <select id={`${idPrefix}-range`} name="range" data-clear-value="7d">
    <option value="24h">Last 24 hours</option>
    <option value="7d" selected>Last 7 days</option>
    <option value="30d">Last 30 days</option>
    <option value="90d">Last 90 days</option>
    <option value="custom">Custom dates</option>
  </select>
</FilterField>
<FilterField label="Start date (UTC)" fieldId={`${idPrefix}-start-date`} containerId={`${idPrefix}-start-date-field`} hidden>
  <input id={`${idPrefix}-start-date`} name="startDate" type="date">
</FilterField>
<FilterField label="End date (UTC)" fieldId={`${idPrefix}-end-date`} containerId={`${idPrefix}-end-date-field`} hidden>
  <input id={`${idPrefix}-end-date`} name="endDate" type="date">
</FilterField>