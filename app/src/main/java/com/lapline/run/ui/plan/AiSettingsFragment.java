package com.lapline.run.ui.plan;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.lapline.run.MainActivity;
import com.lapline.run.R;
import com.lapline.run.ai.AiClient;
import com.lapline.run.ai.AiSettings;
import com.lapline.run.databinding.FragmentAiSettingsBinding;
import com.lapline.run.util.AppPrefs;

import java.util.ArrayList;
import java.util.List;

/** AI provider settings: protocol, base URL, API key, model (with fetch), connection test. */
public class AiSettingsFragment extends Fragment {
    public static final String ARG_ORIGIN = "origin";
    public static final String ORIGIN_SETTINGS = "settings";
    public static final String ORIGIN_PLAN_LIST = "plan_list";
    public static final String ORIGIN_CREATE = "create";
    public static final String ORIGIN_PREVIEW = "preview";

    private FragmentAiSettingsBinding binding;
    private String protocol = AiSettings.PROTOCOL_OPENAI;
    private String originalProtocol = protocol;
    private String originalBaseUrl = "";
    private String originalKey = "";
    private String originalModel = "";
    private boolean loadingFields;
    private AiClient.Cancelable fetchCall;
    private AiClient.Cancelable testCall;
    private boolean fetching;
    private boolean testing;
    private boolean attemptedSave;
    private List<String> fetchedModels = new ArrayList<>();
    private String loadedModelSource;

    public static AiSettingsFragment newInstance(String origin) {
        AiSettingsFragment f = new AiSettingsFragment();
        Bundle b = new Bundle();
        b.putString(ARG_ORIGIN, origin);
        f.setArguments(b);
        return f;
    }

    private String origin() {
        return getArguments() == null ? ORIGIN_SETTINGS : getArguments().getString(ARG_ORIGIN, ORIGIN_SETTINGS);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentAiSettingsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.btnAiBack.setOnClickListener(v -> onBack());
        binding.segOpenai.setOnClickListener(v -> selectProtocol(AiSettings.PROTOCOL_OPENAI));
        binding.segClaude.setOnClickListener(v -> selectProtocol(AiSettings.PROTOCOL_ANTHROPIC));

        protocol = AppPrefs.aiProtocol(requireContext());
        originalProtocol = protocol;
        originalKey = AppPrefs.aiApiKey(requireContext());
        originalBaseUrl = AppPrefs.aiBaseUrl(requireContext());
        originalModel = AppPrefs.aiModel(requireContext());
        loadingFields = true;
        binding.etBaseUrl.setText(originalBaseUrl);
        binding.etApiKey.setText(originalKey);
        binding.acModel.setText(originalModel);
        loadingFields = false;
        renderProtocol();
        updateStatusBadge();
        updateSaveButton();

        binding.btnToggleKey.setOnClickListener(v -> toggleKeyVisibility());
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (loadingFields) return;
                hideTestResult();
                onFieldsChanged();
            }
        };
        binding.etBaseUrl.addTextChangedListener(watcher);
        binding.etApiKey.addTextChangedListener(watcher);
        binding.acModel.addTextChangedListener(watcher);

        binding.btnFetchModels.setOnClickListener(v -> fetchModels());
        binding.btnTest.setOnClickListener(v -> testConnection());

        // Manual model choice from dropdown sets the field and hides the dropdown.
        binding.acModel.setOnItemClickListener((parent, v, position, id) -> {
            Object item = parent.getItemAtPosition(position);
            if (item == null) return;
            binding.acModel.setText(item.toString(), false);
            binding.acModel.setSelection(binding.acModel.getText().length());
        });
        // AutoCompleteTextView only opens its list while typing; a plain tap must open it too.
        binding.acModel.setOnClickListener(v -> showModelDropdown());
        binding.acModel.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) showModelDropdown();
        });
        if (savedInstanceState != null) {
            protocol = savedInstanceState.getString("protocol", protocol);
            renderProtocol();
        }
        syncModelOptions();
        updateSaveButton();
    }

    private void onFieldsChanged() {
        syncModelOptions();
        updateStatusBadge();
        updateSaveButton();
    }

    private String modelSource() {
        String url = text(binding.etBaseUrl);
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        return protocol + "|" + url;
    }

    /** Loads the previously fetched model list for the current protocol + base URL, if any. */
    private void syncModelOptions() {
        if (binding == null) return;
        String src = modelSource();
        if (src.equals(loadedModelSource)) return;
        loadedModelSource = src;
        fetchedModels = new ArrayList<>(AppPrefs.aiModelList(requireContext(), src));
        // Drop any adapter built for the previous source so typing never filters stale models.
        binding.acModel.setAdapter(null);
        if (fetchedModels.isEmpty()) {
            if (!fetching) binding.tvFetchState.setVisibility(View.GONE);
        } else if (!fetching) {
            showFetchState(getString(R.string.ai_model_saved, fetchedModels.size()), false);
        }
        renderModelOptions();
    }

    private void renderModelOptions() {
        if (binding == null) return;
        binding.layoutModelOptions.removeAllViews();
        if (fetchedModels.isEmpty()) {
            binding.layoutModelOptions.setVisibility(View.GONE);
            return;
        }
        binding.layoutModelOptions.setVisibility(View.VISIBLE);
        String current = text(binding.acModel);
        float d = getResources().getDisplayMetrics().density;
        for (String name : fetchedModels) {
            android.widget.TextView chip = new android.widget.TextView(requireContext());
            chip.setText(name);
            chip.setGravity(android.view.Gravity.CENTER);
            chip.setTextSize(13);
            chip.setTypeface(null, android.graphics.Typeface.BOLD);
            chip.setPadding(Math.round(12 * d), Math.round(8 * d), Math.round(12 * d), Math.round(8 * d));
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Math.round(8 * d));
            chip.setLayoutParams(lp);
            boolean selected = name.equals(current);
            chip.setBackgroundResource(selected ? R.drawable.bg_preset_on : R.drawable.bg_preset);
            chip.setTextColor(getResources().getColor(selected ? R.color.white : R.color.ink, null));
            chip.setOnClickListener(x -> {
                binding.acModel.dismissDropDown();
                binding.acModel.setText(name, false);
                binding.acModel.setSelection(binding.acModel.getText().length());
                renderModelOptions();
            });
            binding.layoutModelOptions.addView(chip);
        }
    }

    private void selectProtocol(String p) {
        if (p.equals(protocol)) return;
        protocol = p;
        renderProtocol();
        boolean toClaude = AiSettings.PROTOCOL_ANTHROPIC.equals(p);
        // Replace the URL / model only when empty or still the other protocol's default.
        String url = text(binding.etBaseUrl);
        boolean urlWasDefault = url.isEmpty()
                || url.equals(AiSettings.DEFAULT_OPENAI_URL)
                || url.equals(AiSettings.DEFAULT_ANTHROPIC_URL);
        if (urlWasDefault) {
            loadingFields = true;
            binding.etBaseUrl.setText(toClaude
                    ? AiSettings.DEFAULT_ANTHROPIC_URL : AiSettings.DEFAULT_OPENAI_URL);
            loadingFields = false;
        }
        String model = text(binding.acModel);
        boolean modelWasDefault = model.isEmpty()
                || model.equals(AiSettings.DEFAULT_OPENAI_MODEL)
                || model.equals(AiSettings.DEFAULT_ANTHROPIC_MODEL);
        if (modelWasDefault) {
            loadingFields = true;
            binding.acModel.setText(toClaude
                    ? AiSettings.DEFAULT_ANTHROPIC_MODEL : AiSettings.DEFAULT_OPENAI_MODEL);
            loadingFields = false;
        }
        fetchedModels = new ArrayList<>();
        binding.acModel.setAdapter(null);
        hideTestResult();
        onFieldsChanged();
    }

    private void renderProtocol() {
        boolean openai = !AiSettings.PROTOCOL_ANTHROPIC.equals(protocol);
        styleSegment(binding.segOpenai, openai);
        styleSegment(binding.segClaude, !openai);
        binding.etBaseUrl.setHint(openai ? R.string.ai_base_url_hint : R.string.ai_base_url_claude_hint);
        binding.acModel.setHint(openai ? R.string.ai_model_hint_openai : R.string.ai_model_hint_claude);
    }

    private void styleSegment(android.widget.TextView tv, boolean on) {
        tv.setBackgroundResource(on ? R.drawable.bg_seg_on : 0);
        tv.setTextColor(getResources().getColor(on ? R.color.ink : R.color.ink_muted, null));
        tv.setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    private void toggleKeyVisibility() {
        int type = binding.etApiKey.getInputType();
        // VISIBLE_PASSWORD (0x90) includes the PASSWORD bit (0x10), so test it first.
        boolean visible = (type & InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
        if (visible) {
            binding.etApiKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            binding.btnToggleKey.setText(R.string.ai_api_key_show);
        } else {
            binding.etApiKey.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
            binding.btnToggleKey.setText(R.string.ai_api_key_hide);
        }
        binding.etApiKey.setSelection(binding.etApiKey.getText().length());
    }

    private AiSettings currentSettings() {
        return new AiSettings(protocol, text(binding.etBaseUrl), text(binding.etApiKey), text(binding.acModel));
    }

    private String text(android.widget.EditText et) {
        return et.getText() == null ? "" : et.getText().toString().trim();
    }

    private void updateStatusBadge() {
        boolean ok = currentSettings().configured();
        binding.tvAiStatus.setText(ok ? R.string.ai_badge_on : R.string.ai_badge_off);
        binding.tvAiStatus.setBackgroundResource(ok ? R.drawable.bg_badge_done : R.drawable.bg_badge_fail);
        binding.tvAiStatus.setTextColor(getResources().getColor(ok ? R.color.teal_deep : R.color.ink_muted, null));
    }

    private void updateFieldErrors() {
        String url = text(binding.etBaseUrl);
        String key = text(binding.etApiKey);
        String model = text(binding.acModel);
        boolean urlOk = url.startsWith("https://");
        boolean keyOk = !key.isEmpty();
        boolean modelOk = !model.isEmpty();
        boolean showErrors = dirty() || attemptedSave;
        binding.etBaseUrl.setBackgroundResource(urlOk || !showErrors ? R.drawable.bg_field : R.drawable.bg_field_error);
        binding.tvBaseUrlHelper.setText(!url.isEmpty() && !urlOk
                ? R.string.ai_err_base_url_https : R.string.ai_base_url_helper);
        binding.tvBaseUrlHelper.setTextColor(getResources().getColor(
                !url.isEmpty() && !urlOk ? R.color.danger_ink : R.color.ink_muted, null));
        binding.etApiKey.setBackgroundResource(keyOk || !showErrors ? R.drawable.bg_field : R.drawable.bg_field_error);
        binding.tvApiKeyHelper.setText(keyOk || !showErrors ? R.string.ai_api_key_helper : R.string.ai_err_api_key_required);
        binding.tvApiKeyHelper.setTextColor(getResources().getColor(
                keyOk || !showErrors ? R.color.ink_muted : R.color.danger_ink, null));
        binding.acModel.setBackgroundResource(modelOk || !showErrors ? R.drawable.bg_field : R.drawable.bg_field_error);
    }

    private boolean canSave() {
        AiSettings s = currentSettings();
        return s.configured();
    }

    private void updateSaveButton() {
        boolean ok = canSave();
        stylePrimary(binding.btnAiSave, ok);
        updateFieldErrors();
    }

    private void stylePrimary(android.widget.TextView tv, boolean enabled) {
        tv.setBackgroundResource(enabled ? R.drawable.bg_button_primary : R.drawable.bg_button_secondary);
        tv.setTextColor(getResources().getColor(enabled ? R.color.white : R.color.ink_muted, null));
        tv.setClickable(true);
    }

    private void hideTestResult() {
        binding.tvTestResult.setVisibility(View.GONE);
    }

    private void fetchModels() {
        if (fetching) return;
        String url = text(binding.etBaseUrl);
        String key = text(binding.etApiKey);
        if (!url.startsWith("https://") || key.isEmpty()) {
            showFetchState(getString(R.string.ai_model_need_config), true);
            return;
        }
        AiSettings s = currentSettings();
        final String source = modelSource();
        fetching = true;
        binding.btnFetchModels.setText(R.string.ai_model_fetching);
        binding.btnFetchModels.setEnabled(false);
        binding.pbFetch.setVisibility(View.VISIBLE);
        showFetchState(getString(R.string.ai_model_fetching), false);
        fetchCall = AiClient.listModels(s, new AiClient.Callback<List<String>>() {
            @Override
            public void onSuccess(List<String> value) {
                if (binding == null) return;
                fetching = false;
                binding.btnFetchModels.setText(R.string.ai_model_fetch);
                binding.btnFetchModels.setEnabled(true);
                binding.pbFetch.setVisibility(View.GONE);
                List<String> models = new ArrayList<>(value);
                AppPrefs.setAiModelList(requireContext(), source, models);
                // Fields changed while the request was in flight: keep the cache, leave the current view alone.
                if (!source.equals(modelSource())) {
                    if (fetchedModels.isEmpty()) binding.tvFetchState.setVisibility(View.GONE);
                    else showFetchState(getString(R.string.ai_model_saved, fetchedModels.size()), false);
                    return;
                }
                fetchedModels = models;
                loadedModelSource = source;
                binding.acModel.setAdapter(null);
                renderModelOptions();
                showFetchState(getString(R.string.ai_model_fetched, fetchedModels.size()), false);
            }

            @Override
            public void onError(String message) {
                if (binding == null) return;
                fetching = false;
                binding.btnFetchModels.setText(R.string.ai_model_fetch_retry);
                binding.btnFetchModels.setEnabled(true);
                binding.pbFetch.setVisibility(View.GONE);
                showFetchState(getString(R.string.ai_model_fetch_failed, message), true);
            }
        });
    }

    private void showFetchState(String text, boolean error) {
        binding.tvFetchState.setVisibility(View.VISIBLE);
        binding.tvFetchState.setText(text);
        binding.tvFetchState.setTextColor(getResources().getColor(error ? R.color.danger_ink : R.color.teal_deep, null));
    }

    private void showModelDropdown() {
        if (binding == null || fetchedModels.isEmpty()) return;
        // Fresh adapter each time so a previous typed filter never hides models from the list.
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_dropdown_item_1line, new ArrayList<>(fetchedModels));
        binding.acModel.setAdapter(adapter);
        binding.acModel.setThreshold(0);
        binding.acModel.showDropDown();
    }

    private void testConnection() {
        if (testing) return;
        AiSettings s = currentSettings();
        if (!s.configured()) {
            showTestResult(getString(R.string.ai_test_invalid), false);
            return;
        }
        testing = true;
        binding.btnTest.setText(R.string.ai_test_running);
        binding.btnTest.setEnabled(false);
        binding.pbTest.setVisibility(View.VISIBLE);
        hideTestResult();
        testCall = AiClient.testConnection(s, new AiClient.Callback<String>() {
            @Override
            public void onSuccess(String value) {
                if (binding == null) return;
                testing = false;
                binding.btnTest.setText(R.string.ai_test_title);
                binding.btnTest.setEnabled(true);
                binding.pbTest.setVisibility(View.GONE);
                showTestResult(getString(R.string.ai_test_ok), true);
            }

            @Override
            public void onError(String message) {
                if (binding == null) return;
                testing = false;
                binding.btnTest.setText(R.string.ai_test_title);
                binding.btnTest.setEnabled(true);
                binding.pbTest.setVisibility(View.GONE);
                showTestResult(getString(R.string.ai_test_fail, message), false);
            }
        });
    }

    private void showTestResult(String text, boolean ok) {
        binding.tvTestResult.setVisibility(View.VISIBLE);
        binding.tvTestResult.setText(text);
        binding.tvTestResult.setBackgroundResource(ok ? R.drawable.bg_notice_ai : R.drawable.bg_notice_error);
        binding.tvTestResult.setTextColor(getResources().getColor(ok ? R.color.teal_deep : R.color.danger_ink, null));
    }

    private boolean dirty() {
        AiSettings s = currentSettings();
        return !s.protocol.equals(originalProtocol) || !s.baseUrl.equals(originalBaseUrl)
                || !s.apiKey.equals(originalKey) || !s.model.equals(originalModel);
    }

    private void onBack() {
        if (dirty()) {
            new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                    .setTitle(R.string.discard_title)
                    .setMessage(R.string.discard_msg)
                    .setPositiveButton(R.string.discard_yes, (d, w) -> navigateBack())
                    .setNegativeButton(R.string.discard_no, null)
                    .show();
        } else {
            navigateBack();
        }
    }

    /** Called by MainActivity on back key. */
    public boolean handleBackKey() {
        onBack();
        return true;
    }

    private void navigateBack() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).aiSettingsBack(origin());
        }
    }

    private void save() {
        if (!canSave()) {
            attemptedSave = true;
            updateFieldErrors();
            String msg;
            if (!text(binding.etBaseUrl).startsWith("https://")) msg = getString(R.string.ai_err_base_url_https);
            else if (text(binding.etApiKey).isEmpty()) msg = getString(R.string.ai_err_api_key_required);
            else msg = getString(R.string.ai_err_model_required);
            Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
            return;
        }
        currentSettings().save(requireContext());
        originalProtocol = protocol;
        originalBaseUrl = text(binding.etBaseUrl);
        originalKey = text(binding.etApiKey);
        originalModel = text(binding.acModel);
        Toast.makeText(requireContext(), R.string.ai_saved, Toast.LENGTH_SHORT).show();
        navigateBack();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding == null) return;
        binding.btnAiSave.setOnClickListener(v -> save());
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("protocol", protocol);
    }

    @Override
    public void onDestroyView() {
        if (fetchCall != null) { fetchCall.cancel(); fetchCall = null; }
        if (testCall != null) { testCall.cancel(); testCall = null; }
        fetching = false;
        testing = false;
        // The view is rebuilt on rotation; force syncModelOptions to re-render the saved list next time.
        loadedModelSource = null;
        super.onDestroyView();
        binding = null;
    }
}
