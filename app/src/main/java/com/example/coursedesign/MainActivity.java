package com.example.coursedesign;

import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.math.BigDecimal;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

public class MainActivity extends AppCompatActivity {

    private static final int NEAR_EXPIRY_DAYS = 3;

    private static final long MILLIS_PER_DAY =
            24L * 60L * 60L * 1000L;

    private static final long DATE_CHECK_INTERVAL_MS = 30_000L;
    private static final long SEARCH_DEBOUNCE_MS = 250L;

    private static final int REQUEST_PICK_IMAGE = 1001;

    private static final int FILTER_ALL = 0;
    private static final int FILTER_NORMAL = 1;
    private static final int FILTER_NEAR = 2;
    private static final int FILTER_EXPIRED = 3;
    private static final int FILTER_INVALID = 4;

    private static final int COLOR_NORMAL = Color.rgb(36, 75, 53);
    private static final int COLOR_NEAR = Color.rgb(148, 78, 0);
    private static final int COLOR_EXPIRED = Color.rgb(176, 38, 38);
    private static final int COLOR_INVALID = Color.rgb(96, 70, 133);

    private static final int BACKGROUND_NORMAL =
            Color.rgb(228, 239, 227);
    private static final int BACKGROUND_NEAR =
            Color.rgb(255, 241, 219);
    private static final int BACKGROUND_EXPIRED =
            Color.rgb(255, 231, 231);
    private static final int BACKGROUND_INVALID =
            Color.rgb(239, 232, 248);

    private enum ExpiryStatus {
        NORMAL,
        NEAR,
        EXPIRED,
        INVALID
    }

    private final Handler dateCheckHandler =
            new Handler(Looper.getMainLooper());

    private boolean dateCheckActive = false;
    private boolean updatingFilters = false;

    private String lastDateKey = "";
    private String lastRenderedKeyword;
    private int lastRenderedStorage = -1;
    private int lastRenderedStatus = -1;
    private int lastRenderedCategory = -1;

    private FoodDbHelper dbHelper;
    private FoodExtraDbHelper extraDbHelper;
    private FoodListAdapter foodAdapter;

    private ListView foodListView;
    private TextView summaryTextView;
    private TextView emptyTextView;
    private TextView reminderTextView;
    private TextView nearReminderTextView;
    private TextView expiredReminderTextView;

    private EditText searchEditText;
    private Spinner storageSpinner;
    private Spinner statusSpinner;
    private Spinner categoryFilterSpinner;

    private final List<Food> foods = new ArrayList<>();
    private final List<FoodRow> displayedRows = new ArrayList<>();

    private final Map<Long, FoodExtraDbHelper.ExtraInfo> extraMap =
            new HashMap<>();

    // 当前正在编辑的表单与图片。
    private AlertDialog currentFormDialog;
    private ImageView currentFormImageView;
    private String currentFormImageUri = "";

    private final Runnable dateCheckTask = new Runnable() {
        @Override
        public void run() {
            if (!dateCheckActive) {
                return;
            }

            if (!getCurrentDateKey().equals(lastDateKey)) {
                refreshFoodList();
            }

            dateCheckHandler.postDelayed(
                    this,
                    DATE_CHECK_INTERVAL_MS
            );
        }
    };

    private final Runnable searchTask = new Runnable() {
        @Override
        public void run() {
            renderIfFiltersChanged();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        dbHelper = new FoodDbHelper(this);
        extraDbHelper = new FoodExtraDbHelper(this);

        foodListView = findViewById(R.id.list_food);
        summaryTextView = findViewById(R.id.tv_summary);
        emptyTextView = findViewById(R.id.tv_empty);

        reminderTextView = findViewById(R.id.tv_reminder);
        nearReminderTextView = findViewById(R.id.tv_near_reminder);
        expiredReminderTextView =
                findViewById(R.id.tv_expired_reminder);

        searchEditText = findViewById(R.id.et_search);
        storageSpinner = findViewById(R.id.spinner_storage);
        statusSpinner = findViewById(R.id.spinner_status);
        categoryFilterSpinner =
                findViewById(R.id.spinner_category_filter);

        Button addButton = findViewById(R.id.btn_add_food);
        Button resetButton = findViewById(R.id.btn_reset_filters);

        foodAdapter = new FoodListAdapter();
        foodListView.setAdapter(foodAdapter);
        foodListView.setEmptyView(emptyTextView);

        setupFilters();

        addButton.setOnClickListener(
                v -> showFoodFormDialog(null)
        );

        resetButton.setOnClickListener(
                v -> applyStatusFilter(FILTER_ALL)
        );

        nearReminderTextView.setOnClickListener(
                v -> applyStatusFilter(FILTER_NEAR)
        );

        expiredReminderTextView.setOnClickListener(
                v -> applyStatusFilter(FILTER_EXPIRED)
        );

        foodListView.setOnItemClickListener(
                (parent, view, position, id) -> {
                    if (position >= 0
                            && position < displayedRows.size()) {
                        showFoodActionsDialog(
                                displayedRows.get(position).food
                        );
                    }
                }
        );

        searchEditText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(
                    CharSequence s,
                    int start,
                    int count,
                    int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count) {

                dateCheckHandler.removeCallbacks(searchTask);

                if (!updatingFilters) {
                    dateCheckHandler.postDelayed(
                            searchTask,
                            SEARCH_DEBOUNCE_MS
                    );
                }
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();

        refreshFoodList();

        dateCheckHandler.removeCallbacks(dateCheckTask);
        dateCheckActive = true;
        dateCheckHandler.postDelayed(
                dateCheckTask,
                DATE_CHECK_INTERVAL_MS
        );
    }

    @Override
    protected void onPause() {
        dateCheckActive = false;
        dateCheckHandler.removeCallbacks(dateCheckTask);
        dateCheckHandler.removeCallbacks(searchTask);
        super.onPause();
    }

    private void setupFilters() {
        setSpinnerOptions(
                storageSpinner,
                R.array.storage_filter_options
        );

        setSpinnerOptions(
                statusSpinner,
                R.array.status_filter_options
        );

        setSpinnerOptions(
                categoryFilterSpinner,
                R.array.category_filter_options
        );

        AdapterView.OnItemSelectedListener listener =
                new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(
                            AdapterView<?> parent,
                            View view,
                            int position,
                            long id) {
                        renderIfFiltersChanged();
                    }

                    @Override
                    public void onNothingSelected(
                            AdapterView<?> parent) {
                    }
                };

        storageSpinner.setOnItemSelectedListener(listener);
        statusSpinner.setOnItemSelectedListener(listener);
        categoryFilterSpinner.setOnItemSelectedListener(listener);
    }

    private void setSpinnerOptions(
            Spinner spinner,
            int arrayResource) {

        ArrayAdapter<CharSequence> adapter =
                ArrayAdapter.createFromResource(
                        this,
                        arrayResource,
                        android.R.layout.simple_spinner_item
                );

        adapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
        );

        spinner.setAdapter(adapter);
    }

    private String getSearchKeyword() {
        return searchEditText.getText()
                .toString()
                .trim()
                .toLowerCase(Locale.ROOT);
    }

    private void renderIfFiltersChanged() {
        if (updatingFilters || foodAdapter == null) {
            return;
        }

        String keyword = getSearchKeyword();
        int storage = storageSpinner.getSelectedItemPosition();
        int status = statusSpinner.getSelectedItemPosition();
        int category =
                categoryFilterSpinner.getSelectedItemPosition();

        if (!keyword.equals(lastRenderedKeyword)
                || storage != lastRenderedStorage
                || status != lastRenderedStatus
                || category != lastRenderedCategory
                || !getCurrentDateKey().equals(lastDateKey)) {
            renderFoodList();
        }
    }

    private void refreshFoodList() {
        if (dbHelper == null || extraDbHelper == null) {
            return;
        }

        // 先加载成功，再替换缓存，避免加载失败时清空页面。
        try {
            List<Food> loadedFoods = dbHelper.getAllFoods();

            Map<Long, FoodExtraDbHelper.ExtraInfo> loadedExtras =
                    extraDbHelper.getAllExtras();

            foods.clear();

            if (loadedFoods != null) {
                for (Food food : loadedFoods) {
                    if (food != null) {
                        foods.add(food);
                    }
                }
            }

            extraMap.clear();
            extraMap.putAll(loadedExtras);

            renderFoodList();

        } catch (RuntimeException e) {
            showToast("读取库存失败，请重试");
        }
    }

    private FoodExtraDbHelper.ExtraInfo getExtra(long foodId) {
        FoodExtraDbHelper.ExtraInfo extra = extraMap.get(foodId);

        if (extra == null) {
            return new FoodExtraDbHelper.ExtraInfo(
                    "其他",
                    "",
                    ""
            );
        }

        return extra;
    }

    private void renderFoodList() {
        if (foodAdapter == null
                || searchEditText == null
                || storageSpinner == null
                || statusSpinner == null
                || categoryFilterSpinner == null) {
            return;
        }

        String keyword = getSearchKeyword();
        int storageFilter =
                storageSpinner.getSelectedItemPosition();
        int statusFilter =
                statusSpinner.getSelectedItemPosition();
        int categoryFilter =
                categoryFilterSpinner.getSelectedItemPosition();

        Calendar localToday = Calendar.getInstance();
        long todayAsUtcMillis = getTodayAsUtcMillis(localToday);

        int nearCount = 0;
        int expiredCount = 0;
        int invalidCount = 0;

        displayedRows.clear();

        for (Food food : foods) {
            Long remainingDays = calculateRemainingDays(
                    food.getExpiryDate(),
                    todayAsUtcMillis
            );

            ExpiryStatus status = getExpiryStatus(remainingDays);
            FoodExtraDbHelper.ExtraInfo extra =
                    getExtra(food.getId());

            switch (status) {
                case NEAR:
                    nearCount++;
                    break;
                case EXPIRED:
                    expiredCount++;
                    break;
                case INVALID:
                    invalidCount++;
                    break;
                default:
                    break;
            }

            boolean nameMatches = safeText(food.getName())
                    .toLowerCase(Locale.ROOT)
                    .contains(keyword);

            if (nameMatches
                    && matchesStorage(
                    food.getStorage(),
                    storageFilter
            )
                    && matchesStatus(status, statusFilter)
                    && matchesCategory(
                    extra.category,
                    categoryFilter
            )) {

                displayedRows.add(
                        new FoodRow(
                                food,
                                extra,
                                remainingDays,
                                status
                        )
                );
            }
        }

        sortDisplayedRows();

        emptyTextView.setText(
                foods.isEmpty()
                        ? "库存还是空的\n点击下方按钮添加第一项食品"
                        : "没有符合条件的食品\n请修改搜索词或筛选条件"
        );

        summaryTextView.setText(
                getString(
                        R.string.inventory_summary,
                        foods.size(),
                        nearCount,
                        expiredCount,
                        displayedRows.size()
                )
        );

        updateReminder(nearCount, expiredCount, invalidCount);

        lastRenderedKeyword = keyword;
        lastRenderedStorage = storageFilter;
        lastRenderedStatus = statusFilter;
        lastRenderedCategory = categoryFilter;
        lastDateKey = getDateKey(localToday);

        foodAdapter.notifyDataSetChanged();
    }

    private void sortDisplayedRows() {
        Collections.sort(displayedRows, (left, right) -> {
            Long leftDays = left.remainingDays;
            Long rightDays = right.remainingDays;

            if (leftDays == null && rightDays == null) {
                return Long.compare(
                        left.food.getId(),
                        right.food.getId()
                );
            }

            if (leftDays == null) {
                return 1;
            }

            if (rightDays == null) {
                return -1;
            }

            int result = Long.compare(leftDays, rightDays);

            return result != 0
                    ? result
                    : Long.compare(
                    left.food.getId(),
                    right.food.getId()
            );
        });
    }

    private boolean matchesCategory(
            String category,
            int filterPosition) {

        if (filterPosition <= 0) {
            return true;
        }

        Object selected = categoryFilterSpinner.getSelectedItem();

        return selected != null
                && selected.toString().equals(category);
    }

    private boolean matchesStorage(String storage, int filter) {
        String normalized = safeText(storage).trim();

        switch (filter) {
            case 1:
                return "冷藏".equals(normalized);
            case 2:
                return "冷冻".equals(normalized);
            case 3:
                return "常温".equals(normalized);
            case 4:
                return !"冷藏".equals(normalized)
                        && !"冷冻".equals(normalized)
                        && !"常温".equals(normalized);
            default:
                return true;
        }
    }

    private ExpiryStatus getExpiryStatus(Long remainingDays) {
        if (remainingDays == null) {
            return ExpiryStatus.INVALID;
        }

        if (remainingDays < 0) {
            return ExpiryStatus.EXPIRED;
        }

        if (remainingDays <= NEAR_EXPIRY_DAYS) {
            return ExpiryStatus.NEAR;
        }

        return ExpiryStatus.NORMAL;
    }

    private boolean matchesStatus(
            ExpiryStatus status,
            int filter) {

        switch (filter) {
            case FILTER_NORMAL:
                return status == ExpiryStatus.NORMAL;
            case FILTER_NEAR:
                return status == ExpiryStatus.NEAR;
            case FILTER_EXPIRED:
                return status == ExpiryStatus.EXPIRED;
            case FILTER_INVALID:
                return status == ExpiryStatus.INVALID;
            default:
                return true;
        }
    }

    private void updateReminder(
            int nearCount,
            int expiredCount,
            int invalidCount) {

        nearReminderTextView.setText(
                nearCount > 0
                        ? "临期 " + nearCount + " 项 · 点击查看"
                        : "临期 0 项"
        );

        expiredReminderTextView.setText(
                expiredCount > 0
                        ? "已过期 " + expiredCount + " 项 · 点击查看"
                        : "已过期 0 项"
        );

        nearReminderTextView.setEnabled(nearCount > 0);
        expiredReminderTextView.setEnabled(expiredCount > 0);

        nearReminderTextView.setAlpha(
                nearCount > 0 ? 1.0f : 0.6f
        );

        expiredReminderTextView.setAlpha(
                expiredCount > 0 ? 1.0f : 0.6f
        );

        String message;
        int messageColor;

        if (foods.isEmpty()) {
            message = "添加食品后，这里会显示到期提醒。";
            messageColor = COLOR_NORMAL;
        } else if (expiredCount > 0) {
            message = "有已过期食品，请及时检查处理，勿直接食用。";
            messageColor = COLOR_EXPIRED;
        } else if (nearCount > 0) {
            message = "有临期食品，请检查保存情况并优先安排使用。";
            messageColor = COLOR_NEAR;
        } else {
            message = "当前暂无临期或过期食品。";
            messageColor = COLOR_NORMAL;
        }

        if (invalidCount > 0) {
            message += "\n另有 " + invalidCount
                    + " 项到期日期异常，请筛选后编辑修正。";

            if (nearCount == 0 && expiredCount == 0) {
                messageColor = COLOR_INVALID;
            }
        }

        reminderTextView.setText(message);
        reminderTextView.setTextColor(messageColor);
    }

    private void applyStatusFilter(int targetStatus) {
        dateCheckHandler.removeCallbacks(searchTask);
        updatingFilters = true;

        try {
            searchEditText.setText("");
            searchEditText.clearFocus();

            storageSpinner.setSelection(0);
            categoryFilterSpinner.setSelection(0);
            statusSpinner.setSelection(targetStatus);
        } finally {
            updatingFilters = false;
        }

        hideKeyboard();
        renderFoodList();
        foodListView.setSelection(0);
    }

    private void hideKeyboard() {
        InputMethodManager manager =
                (InputMethodManager) getSystemService(
                        Context.INPUT_METHOD_SERVICE
                );

        if (manager != null) {
            manager.hideSoftInputFromWindow(
                    searchEditText.getWindowToken(),
                    0
            );
        }
    }

    private void showFoodFormDialog(Food editingFood) {
        View dialogView = getLayoutInflater().inflate(
                R.layout.dialog_add_food,
                null
        );

        EditText nameEditText =
                dialogView.findViewById(R.id.et_food_name);
        EditText quantityEditText =
                dialogView.findViewById(R.id.et_quantity);
        EditText unitEditText =
                dialogView.findViewById(R.id.et_unit);
        EditText storageEditText =
                dialogView.findViewById(R.id.et_storage);
        EditText purchaseEditText =
                dialogView.findViewById(R.id.et_purchase_date);
        EditText expiryEditText =
                dialogView.findViewById(R.id.et_expiry_date);

        Spinner categorySpinner =
                dialogView.findViewById(R.id.spinner_food_category);

        ImageView imageView =
                dialogView.findViewById(R.id.iv_food_preview);

        Button chooseImageButton =
                dialogView.findViewById(R.id.btn_choose_image);
        Button clearImageButton =
                dialogView.findViewById(R.id.btn_clear_image);
        Button clearPurchaseButton =
                dialogView.findViewById(R.id.btn_clear_purchase_date);

        setSpinnerOptions(
                categorySpinner,
                R.array.food_category_options
        );

        currentFormImageView = imageView;
        currentFormImageUri = "";

        if (editingFood == null) {
            quantityEditText.setText("1");
            unitEditText.setText("个");
            storageEditText.setText("冷藏");

            purchaseEditText.setText(getTodayDateText());

            // 新增时默认“其他”，避免随意给食品指定类别。
            selectSpinnerValue(categorySpinner, "其他");

        } else {
            FoodExtraDbHelper.ExtraInfo extra =
                    getExtra(editingFood.getId());

            nameEditText.setText(safeText(editingFood.getName()));

            double quantity = editingFood.getQuantity();

            if (Double.isNaN(quantity)
                    || Double.isInfinite(quantity)
                    || quantity <= 0) {
                quantityEditText.setText("");
            } else {
                quantityEditText.setText(formatQuantity(quantity));
            }

            unitEditText.setText(safeText(editingFood.getUnit()));
            storageEditText.setText(
                    safeText(editingFood.getStorage())
            );

            purchaseEditText.setText(extra.purchaseDate);
            expiryEditText.setText(
                    safeText(editingFood.getExpiryDate())
            );

            selectSpinnerValue(categorySpinner, extra.category);

            currentFormImageUri = extra.imageUri;
        }

        displayImage(imageView, currentFormImageUri);

        purchaseEditText.setOnClickListener(
                v -> showDatePicker(purchaseEditText)
        );

        expiryEditText.setOnClickListener(
                v -> showDatePicker(expiryEditText)
        );

        clearPurchaseButton.setOnClickListener(v -> {
            purchaseEditText.setText("");
            purchaseEditText.setError(null);
        });

        chooseImageButton.setOnClickListener(
                v -> openImagePicker()
        );

        clearImageButton.setOnClickListener(v -> {
            currentFormImageUri = "";
            displayImage(imageView, "");
        });

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(
                        editingFood == null ? "添加食品" : "编辑食品"
                )
                .setView(dialogView)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .create();

        currentFormDialog = dialog;

        dialog.setOnDismissListener(dialogInterface -> {
            if (currentFormDialog == dialog) {
                currentFormDialog = null;
                currentFormImageView = null;
                currentFormImageUri = "";
            }
        });

        dialog.setOnShowListener(dialogInterface -> {
            Button saveButton =
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE);

            saveButton.setOnClickListener(v -> {
                String name =
                        nameEditText.getText().toString().trim();
                String quantityText =
                        quantityEditText.getText().toString().trim();
                String unit =
                        unitEditText.getText().toString().trim();
                String storage =
                        storageEditText.getText().toString().trim();
                String purchase =
                        purchaseEditText.getText().toString().trim();
                String expiry =
                        expiryEditText.getText().toString().trim();

                Object categoryItem =
                        categorySpinner.getSelectedItem();

                String category = categoryItem == null
                        ? "其他"
                        : categoryItem.toString();

                nameEditText.setError(null);
                quantityEditText.setError(null);
                unitEditText.setError(null);
                storageEditText.setError(null);
                purchaseEditText.setError(null);
                expiryEditText.setError(null);

                if (name.isEmpty()) {
                    nameEditText.setError("请输入食品名称");
                    nameEditText.requestFocus();
                    return;
                }

                if (quantityText.isEmpty()) {
                    quantityEditText.setError("请输入数量");
                    quantityEditText.requestFocus();
                    return;
                }

                double quantity;

                try {
                    quantity = Double.parseDouble(quantityText);
                } catch (NumberFormatException e) {
                    quantityEditText.setError("请输入有效的数字");
                    quantityEditText.requestFocus();
                    return;
                }

                if (Double.isNaN(quantity)
                        || Double.isInfinite(quantity)
                        || quantity <= 0) {
                    quantityEditText.setError(
                            "数量必须是大于 0 的有效数字"
                    );
                    quantityEditText.requestFocus();
                    return;
                }

                if (unit.isEmpty()) {
                    unitEditText.setError(
                            "请输入单位，例如个、盒、kg"
                    );
                    unitEditText.requestFocus();
                    return;
                }

                if (storage.isEmpty()) {
                    storageEditText.setError("请输入存放位置");
                    storageEditText.requestFocus();
                    return;
                }

                Date expiryDate = parseDateStrictly(expiry);

                if (expiryDate == null) {
                    expiryEditText.setError("请选择有效的到期日期");
                    showToast("请选择有效的到期日期");
                    return;
                }

                // 购买日期允许留空，兼容不知道购买日期的旧库存。
                if (!purchase.isEmpty()) {
                    Date purchaseDate = parseDateStrictly(purchase);

                    if (purchaseDate == null) {
                        purchaseEditText.setError(
                                "请选择有效的购买日期"
                        );
                        showToast("购买日期无效");
                        return;
                    }

                    long todayAsUtcMillis =
                            getTodayAsUtcMillis(
                                    Calendar.getInstance()
                            );

                    if (purchaseDate.getTime() > todayAsUtcMillis) {
                        purchaseEditText.setError(
                                "购买日期不能晚于今天"
                        );
                        showToast("购买日期不能晚于今天");
                        return;
                    }

                    // 不禁止“购买日期晚于到期日期”，
                    // 以保留记录已过期食品的能力。
                }

                long foodId;

                try {
                    if (editingFood == null) {
                        foodId = dbHelper.insertFood(
                                name,
                                quantity,
                                unit,
                                storage,
                                expiry
                        );

                        if (foodId == -1) {
                            showToast("保存失败，请重试");
                            return;
                        }

                    } else {
                        int updatedRows = dbHelper.updateFood(
                                editingFood.getId(),
                                name,
                                quantity,
                                unit,
                                storage,
                                expiry
                        );

                        if (updatedRows <= 0) {
                            showToast("保存失败，请重试");
                            return;
                        }

                        foodId = editingFood.getId();
                    }

                } catch (RuntimeException e) {
                    showToast("保存失败，请重试");
                    return;
                }

                boolean extraSaved;

                try {
                    extraSaved = extraDbHelper.saveExtra(
                            foodId,
                            category,
                            purchase,
                            currentFormImageUri
                    );
                } catch (RuntimeException e) {
                    extraSaved = false;
                }

                refreshFoodList();
                dialog.dismiss();

                if (extraSaved) {
                    showToast(
                            editingFood == null
                                    ? "食品已添加"
                                    : "食品已更新"
                    );
                } else {
                    // 两个数据库不是同一个事务，
                    // 如扩展信息保存失败，明确提示，
                    // 并关闭新增表单以防重复插入基础库存。
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("部分信息已保存")
                            .setMessage(
                                    "食品基础信息已保存，"
                                            + "但分类、购买日期或图片保存失败。"
                                            + "\n请点击该食品重新编辑补充，"
                                            + "不要重复添加。"
                            )
                            .setPositiveButton("知道了", null)
                            .show();
                }
            });
        });

        dialog.show();
    }

    private void selectSpinnerValue(
            Spinner spinner,
            String value) {

        for (int i = 0; i < spinner.getCount(); i++) {
            Object item = spinner.getItemAtPosition(i);

            if (item != null && item.toString().equals(value)) {
                spinner.setSelection(i);
                return;
            }
        }

        spinner.setSelection(
                Math.max(0, spinner.getCount() - 1)
        );
    }

    /**
     * 使用系统文档选择器。
     *
     * ACTION_OPEN_DOCUMENT 支持持久化读取权限，
     * 不需要申请整个相册的读取权限。
     */
    @SuppressWarnings("deprecation")
    private void openImagePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");

        intent.addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        );

        try {
            startActivityForResult(intent, REQUEST_PICK_IMAGE);
        } catch (android.content.ActivityNotFoundException e) {
            showToast("当前设备没有可用的图片选择器");
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(
            int requestCode,
            int resultCode,
            Intent data) {

        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode != REQUEST_PICK_IMAGE
                || resultCode != RESULT_OK
                || data == null
                || data.getData() == null) {
            return;
        }

        if (currentFormDialog == null
                || !currentFormDialog.isShowing()
                || currentFormImageView == null) {
            showToast("编辑表单已关闭，请重新选择图片");
            return;
        }

        Uri uri = data.getData();

        int readFlags = data.getFlags()
                & Intent.FLAG_GRANT_READ_URI_PERMISSION;

        if (readFlags == 0) {
            showToast("未获得图片读取权限，请重新选择");
            return;
        }

        try {
            getContentResolver().takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
            );
        } catch (RuntimeException e) {
            showToast("无法保留此图片的读取权限，请选择其他图片");
            return;
        }

        if (displayImage(
                currentFormImageView,
                uri.toString()
        )) {
            currentFormImageUri = uri.toString();
        } else {
            // 预览失败时保留原选择。
            displayImage(
                    currentFormImageView,
                    currentFormImageUri
            );
            showToast("图片无法读取，请选择其他图片");
        }
    }

    /**
     * 每次绑定都先清空旧图片，避免 ListView 复用串图。
     * 图片失效时显示系统占位图，不让页面崩溃。
     */
    private boolean displayImage(
            ImageView imageView,
            String imageUri) {

        imageView.setImageDrawable(null);

        if (safeText(imageUri).isEmpty()) {
            imageView.setImageResource(
                    android.R.drawable.ic_menu_gallery
            );
            return true;
        }

        try {
            imageView.setImageURI(Uri.parse(imageUri));

            if (imageView.getDrawable() != null) {
                return true;
            }
        } catch (RuntimeException e) {
            // 原图片被删除、权限失效等情况下使用占位图。
        }

        imageView.setImageResource(
                android.R.drawable.ic_menu_gallery
        );

        return false;
    }

    private void showFoodActionsDialog(Food food) {
        String[] actions = {"编辑食品", "删除食品"};

        new AlertDialog.Builder(this)
                .setTitle(getFoodDisplayName(food))
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) {
                        showFoodFormDialog(food);
                    } else if (which == 1) {
                        showDeleteDialog(food);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showDeleteDialog(Food food) {
        new AlertDialog.Builder(this)
                .setTitle("删除食品")
                .setMessage(
                        "确定删除“" + getFoodDisplayName(food)
                                + "”吗？删除后无法恢复。"
                )
                .setPositiveButton("删除", (dialog, which) -> {
                    int deletedRows;

                    try {
                        deletedRows = dbHelper.deleteFood(
                                food.getId()
                        );
                    } catch (RuntimeException e) {
                        showToast("删除失败，请重试");
                        return;
                    }

                    boolean extraDeleted = true;

                    if (deletedRows > 0) {
                        try {
                            extraDbHelper.deleteExtra(food.getId());
                        } catch (RuntimeException e) {
                            extraDeleted = false;
                        }
                    }

                    refreshFoodList();

                    if (deletedRows <= 0) {
                        showToast("删除失败，请重试");
                    } else if (!extraDeleted) {
                        showToast("食品已删除，但扩展记录清理失败");
                    } else {
                        showToast("食品已删除");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showDatePicker(EditText targetEditText) {
        Calendar calendar = Calendar.getInstance();

        int initialYear = calendar.get(Calendar.YEAR);
        int initialMonth = calendar.get(Calendar.MONTH);
        int initialDay = calendar.get(Calendar.DAY_OF_MONTH);

        Date selectedDate = parseDateStrictly(
                targetEditText.getText().toString().trim()
        );

        if (selectedDate != null) {
            Calendar selectedCalendar = Calendar.getInstance(
                    TimeZone.getTimeZone("UTC"),
                    Locale.US
            );

            selectedCalendar.setTime(selectedDate);

            initialYear = selectedCalendar.get(Calendar.YEAR);
            initialMonth = selectedCalendar.get(Calendar.MONTH);
            initialDay =
                    selectedCalendar.get(Calendar.DAY_OF_MONTH);
        }

        DatePickerDialog picker = new DatePickerDialog(
                this,
                (view, year, month, dayOfMonth) -> {
                    targetEditText.setText(
                            String.format(
                                    Locale.US,
                                    "%04d-%02d-%02d",
                                    year,
                                    month + 1,
                                    dayOfMonth
                            )
                    );

                    targetEditText.setError(null);
                },
                initialYear,
                initialMonth,
                initialDay
        );

        picker.show();
    }

    private Date parseDateStrictly(String dateText) {
        if (dateText == null
                || !dateText.matches(
                "[0-9]{4}-[0-9]{2}-[0-9]{2}"
        )) {
            return null;
        }

        SimpleDateFormat formatter =
                new SimpleDateFormat("yyyy-MM-dd", Locale.US);

        formatter.setTimeZone(TimeZone.getTimeZone("UTC"));
        formatter.setLenient(false);

        ParsePosition position = new ParsePosition(0);
        Date parsedDate = formatter.parse(dateText, position);

        if (parsedDate == null
                || position.getIndex() != dateText.length()) {
            return null;
        }

        return parsedDate;
    }

    private long getTodayAsUtcMillis(Calendar localToday) {
        Calendar todayAsUtc = Calendar.getInstance(
                TimeZone.getTimeZone("UTC"),
                Locale.US
        );

        todayAsUtc.clear();

        todayAsUtc.set(
                localToday.get(Calendar.YEAR),
                localToday.get(Calendar.MONTH),
                localToday.get(Calendar.DAY_OF_MONTH),
                0,
                0,
                0
        );

        return todayAsUtc.getTimeInMillis();
    }

    private Long calculateRemainingDays(
            String expiryDate,
            long todayAsUtcMillis) {

        Date expiry = parseDateStrictly(expiryDate);

        if (expiry == null) {
            return null;
        }

        return (expiry.getTime() - todayAsUtcMillis)
                / MILLIS_PER_DAY;
    }

    private String getTodayDateText() {
        Calendar calendar = Calendar.getInstance();

        return String.format(
                Locale.US,
                "%04d-%02d-%02d",
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH) + 1,
                calendar.get(Calendar.DAY_OF_MONTH)
        );
    }

    private String getCurrentDateKey() {
        return getDateKey(Calendar.getInstance());
    }

    private String getDateKey(Calendar calendar) {
        return calendar.getTimeZone().getID()
                + "|"
                + calendar.get(Calendar.YEAR)
                + "-"
                + (calendar.get(Calendar.MONTH) + 1)
                + "-"
                + calendar.get(Calendar.DAY_OF_MONTH);
    }

    private String getStatusText(FoodRow row) {
        switch (row.status) {
            case INVALID:
                return "日期异常，请编辑检查";
            case EXPIRED:
                return "已过期 " + (-row.remainingDays) + " 天";
            case NEAR:
                return row.remainingDays == 0
                        ? "临期：今天到期"
                        : "临期：剩余 "
                        + row.remainingDays + " 天";
            default:
                return "正常：剩余 "
                        + row.remainingDays + " 天";
        }
    }

    private int getStatusColor(ExpiryStatus status) {
        switch (status) {
            case INVALID:
                return COLOR_INVALID;
            case EXPIRED:
                return COLOR_EXPIRED;
            case NEAR:
                return COLOR_NEAR;
            default:
                return COLOR_NORMAL;
        }
    }

    private int getStatusBackground(ExpiryStatus status) {
        switch (status) {
            case INVALID:
                return BACKGROUND_INVALID;
            case EXPIRED:
                return BACKGROUND_EXPIRED;
            case NEAR:
                return BACKGROUND_NEAR;
            default:
                return BACKGROUND_NORMAL;
        }
    }

    private String formatQuantity(double quantity) {
        if (Double.isNaN(quantity)
                || Double.isInfinite(quantity)
                || quantity <= 0) {
            return "数量异常";
        }

        return BigDecimal.valueOf(quantity)
                .stripTrailingZeros()
                .toPlainString();
    }

    private String safeText(String value) {
        return value == null ? "" : value;
    }

    private String getFoodDisplayName(Food food) {
        String name = safeText(food.getName()).trim();
        return name.isEmpty() ? "未命名食品" : name;
    }

    private void showToast(String message) {
        Toast.makeText(
                this,
                message,
                Toast.LENGTH_SHORT
        ).show();
    }

    private static class FoodRow {

        final Food food;
        final FoodExtraDbHelper.ExtraInfo extra;
        final Long remainingDays;
        final ExpiryStatus status;

        FoodRow(
                Food food,
                FoodExtraDbHelper.ExtraInfo extra,
                Long remainingDays,
                ExpiryStatus status) {

            this.food = food;
            this.extra = extra;
            this.remainingDays = remainingDays;
            this.status = status;
        }
    }

    private class FoodListAdapter extends BaseAdapter {

        @Override
        public int getCount() {
            return displayedRows.size();
        }

        @Override
        public Food getItem(int position) {
            return displayedRows.get(position).food;
        }

        @Override
        public long getItemId(int position) {
            return getItem(position).getId();
        }

        @Override
        public View getView(
                int position,
                View convertView,
                ViewGroup parent) {

            FoodViewHolder holder;

            if (convertView == null) {
                convertView = LayoutInflater.from(MainActivity.this)
                        .inflate(
                                R.layout.item_food,
                                parent,
                                false
                        );

                holder = new FoodViewHolder();

                holder.imageView =
                        convertView.findViewById(
                                R.id.iv_food_image
                        );
                holder.nameTextView =
                        convertView.findViewById(
                                R.id.tv_food_name
                        );
                holder.categoryTextView =
                        convertView.findViewById(
                                R.id.tv_food_category
                        );
                holder.quantityTextView =
                        convertView.findViewById(
                                R.id.tv_food_quantity
                        );
                holder.purchaseTextView =
                        convertView.findViewById(
                                R.id.tv_food_purchase
                        );
                holder.expiryTextView =
                        convertView.findViewById(
                                R.id.tv_food_expiry
                        );
                holder.statusTextView =
                        convertView.findViewById(
                                R.id.tv_food_status
                        );

                convertView.setTag(holder);

            } else {
                holder = (FoodViewHolder) convertView.getTag();
            }

            FoodRow row = displayedRows.get(position);
            Food food = row.food;
            FoodExtraDbHelper.ExtraInfo extra = row.extra;

            holder.nameTextView.setText(
                    getFoodDisplayName(food)
            );

            holder.categoryTextView.setText(
                    "分类：" + extra.category
            );

            holder.quantityTextView.setText(
                    "剩余 " + formatQuantity(food.getQuantity())
                            + " " + safeText(food.getUnit())
                            + " · " + safeText(food.getStorage())
            );

            holder.purchaseTextView.setText(
                    "购买日期："
                            + (extra.purchaseDate.isEmpty()
                            ? "未填写"
                            : extra.purchaseDate)
            );

            String expiry = safeText(food.getExpiryDate());

            holder.expiryTextView.setText(
                    "到期日期："
                            + (expiry.isEmpty() ? "未填写" : expiry)
            );

            holder.statusTextView.setText(getStatusText(row));
            holder.statusTextView.setTextColor(
                    getStatusColor(row.status)
            );
            holder.statusTextView.setBackgroundColor(
                    getStatusBackground(row.status)
            );

            displayImage(holder.imageView, extra.imageUri);

            holder.imageView.setContentDescription(
                    getFoodDisplayName(food) + "的图片"
            );

            return convertView;
        }
    }

    private static class FoodViewHolder {
        ImageView imageView;
        TextView nameTextView;
        TextView categoryTextView;
        TextView quantityTextView;
        TextView purchaseTextView;
        TextView expiryTextView;
        TextView statusTextView;
    }

    @Override
    protected void onDestroy() {
        dateCheckActive = false;

        dateCheckHandler.removeCallbacks(dateCheckTask);
        dateCheckHandler.removeCallbacks(searchTask);

        if (currentFormDialog != null) {
            currentFormDialog.dismiss();
        }

        if (dbHelper != null) {
            dbHelper.close();
        }

        if (extraDbHelper != null) {
            extraDbHelper.close();
        }

        super.onDestroy();
    }
}