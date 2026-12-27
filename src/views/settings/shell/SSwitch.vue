<script setup lang="ts">
// The on/off switch of a row. A thin wrapper over the app-wide `.switch` control so a page binds it
// with `v-model` and tests find the input through `testid`.
const props = defineProps<{
  modelValue: boolean;
  /** Keep the last confirmed value while the host decides whether to accept a change. */
  controlled?: boolean;
  disabled?: boolean;
  /** The accessible name when the row's own label is not next to the switch. */
  label?: string;
  testid?: string;
}>();
const emit = defineEmits<{
  "update:modelValue": [value: boolean];
  change: [value: boolean];
}>();

function onChange(event: Event) {
  const input = event.target as HTMLInputElement;
  const checked = input.checked;
  if (props.controlled) input.checked = props.modelValue;
  emit("update:modelValue", checked);
  emit("change", checked);
}
</script>

<template>
  <label class="switch">
    <input
      type="checkbox"
      :checked="modelValue"
      :disabled="disabled"
      :aria-label="label"
      :data-testid="testid"
      @change="onChange"
    />
    <span class="track"></span>
  </label>
</template>
