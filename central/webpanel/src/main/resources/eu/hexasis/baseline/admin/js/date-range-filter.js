const DAY_MILLIS = 24 * 60 * 60 * 1000;

export function initializeDateRangeFilter({ range, startDate, endDate, startDateField, endDateField }) {
  const updateFields = () => {
    const isCustom = range.value === "custom";
    startDateField.hidden = !isCustom;
    endDateField.hidden = !isCustom;
    startDate.required = isCustom;
    endDate.required = isCustom;
    const today = new Date();
    const todayValue = today.toISOString().slice(0, 10);
    startDate.max = todayValue;
    endDate.max = todayValue;
    endDate.min = startDate.value;
    if (isCustom && (!startDate.value || !endDate.value)) {
      if (!startDate.value) startDate.value = new Date(today.getTime() - 6 * DAY_MILLIS).toISOString().slice(0, 10);
      if (!endDate.value) endDate.value = todayValue;
      endDate.min = startDate.value;
    }
  };

  range.addEventListener("change", updateFields);
  updateFields();

  return {
    reset() {
      range.value = range.dataset.clearValue || "7d";
      startDate.value = "";
      endDate.value = "";
      updateFields();
    },
    appendTo(parameters) {
      if (range.value !== "custom") return null;
      if (!startDate.value || !endDate.value) return "Choose both a start and end date.";
      if (startDate.value > endDate.value) return "Start date must not be after end date.";
      parameters.set("startDate", startDate.value);
      parameters.set("endDate", endDate.value);
      return null;
    },
    periodLabel() {
      return range.value === "custom"
        ? `${startDate.value} through ${endDate.value} UTC`
        : range.value;
    }
  };
}