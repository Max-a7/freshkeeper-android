package com.example.coursedesign;

import android.app.DatePickerDialog;
import android.content.Context;
import android.graphics.Color;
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
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

public class MainActivity extends AppCompatActivity {

    // 今天到期以及未来 1～3 天到期的食品归为临期。
    private static final int NEAR_EXPIRY_DAYS = 3;

    private static final long MILLIS_PER_DAY =
            24L * 60L * 60L * 1000L;

    // 仅在首页处于前台时检查日期或时区变化。
    private static final long DATE_CHECK_INTERVAL_MS = 30_000L;

    // 与 status_filter_options 中的顺序保持一致。
    private static final int FILTER_ALL = 0;
    private static final int FILTER_NORMAL = 1;
    private static final int FILTER_NEAR = 2;
    private static final int FILTER_EXPIRED = 3;

    private static final int COLOR_NORMAL = Color.rgb(36, 75, 53);
    private static final int COLOR_NEAR = Color.rgb(148, 78, 0);
    private static final int COLOR_EXPIRED = Color.rgb(176, 38, 38);
    private static final int COLOR_INVALID = Color.rgb(96, 70, 133);

    private static final int BACKGROUND_NORMAL = Color.rgb(228, 239, 227);
    private static final int BACKGROUND_NEAR = Color.rgb(255, 241, 219);
    private static final int BACKGROUND_EXPIRED = Color.rgb(255, 231, 231);
    private static final int BACKGROUND_INVALID = Color.rgb(239, 232, 248);

    private enum ExpiryStatus {
        NORMAL,
        NEAR,
        EXPIRED,
        INVALID
    }

    private final Handler dateCheckHandler =
            new Handler(Looper.getMainLooper());

    private boolean dateCheckActive = false;
    private String lastDateKey = "";

    // 批量更新筛选条件时，暂时停止 TextWatcher 触发刷新。
    private boolean updatingFilters = false;

    // 记录上次渲染使用的条件，避免 Spinner 回调重复刷新。
    private String lastRenderedKeyword;
    private int lastRenderedStorage = -1;
    private int lastRenderedStatus = -1;

    private FoodDbHelper dbHelper;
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

    // 全部库存，用于全局统计。
    private final List<Food> foods = new ArrayList<>();

    // 列表缓存食品及其本次刷新计算的到期状态。
    private final List<FoodRow> displayedRows = new ArrayList<>();

    private final Runnable dateCheckTask = new Runnable() {
        @Override
        public void run() {
            if (!dateCheckActive) {
                return;
            }

            String currentDateKey = getCurrentDateKey();

            if (!currentDateKey.equals(lastDateKey)) {
                refreshFoodList();
            }

            dateCheckHandler.postDelayed(
                    this,
                    DATE_CHECK_INTERVAL_MS
            );
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        dbHelper = new FoodDbHelper(this);

        foodListView = findViewById(R.id.list_food);
        summaryTextView = findViewById(R.id.tv_summary);
        emptyTextView = findViewById(R.id.tv_empty);

        reminderTextView = findViewById(R.id.tv_reminder);
        nearReminderTextView = findViewById(R.id.tv_near_reminder);
        expiredReminderTextView = findViewById(R.id.tv_expired_reminder);

        searchEditText = findViewById(R.id.et_search);
        storageSpinner = findViewById(R.id.spinner_storage);
        statusSpinner = findViewById(R.id.spinner_status);

        Button addButton = findViewById(R.id.btn_add_food);
        Button resetFiltersButton =
                findViewById(R.id.btn_reset_filters);

        foodAdapter = new FoodListAdapter();
        foodListView.setAdapter(foodAdapter);
        foodListView.setEmptyView(emptyTextView);

        setupFilters();

        addButton.setOnClickListener(
                v -> showFoodFormDialog(null)
        );

        resetFiltersButton.setOnClickListener(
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
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                renderIfFiltersChanged();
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
        super.onPause();
    }

    private void setupFilters() {
        ArrayAdapter<CharSequence> storageAdapter =
                ArrayAdapter.createFromResource(
                        this,
                        R.array.storage_filter_options,
                        android.R.layout.simple_spinner_item
                );

        storageAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
        );

        storageSpinner.setAdapter(storageAdapter);

        ArrayAdapter<CharSequence> statusAdapter =
                ArrayAdapter.createFromResource(
                        this,
                        R.array.status_filter_options,
                        android.R.layout.simple_spinner_item
                );

        statusAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item
        );

        statusSpinner.setAdapter(statusAdapter);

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
                    public void onNothingSelected(AdapterView<?> parent) {
                    }
                };

        storageSpinner.setOnItemSelectedListener(listener);
        statusSpinner.setOnItemSelectedListener(listener);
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
        int storageFilter = storageSpinner.getSelectedItemPosition();
        int statusFilter = statusSpinner.getSelectedItemPosition();

        if (!keyword.equals(lastRenderedKeyword)
                || storageFilter != lastRenderedStorage
                || statusFilter != lastRenderedStatus
                || !getCurrentDateKey().equals(lastDateKey)) {
            renderFoodList();
        }
    }

    private void refreshFoodList() {
        if (dbHelper == null) {
            return;
        }

        foods.clear();

        // 保留 FoodDbHelper.getAllFoods() 返回的顺序。
        List<Food> loadedFoods = dbHelper.getAllFoods();

        if (loadedFoods != null) {
            for (Food food : loadedFoods) {
                if (food != null) {
                    foods.add(food);
                }
            }
        }

        // 数据变化时必须刷新，不能只检查筛选条件。
        renderFoodList();
    }

    private void renderFoodList() {
        if (foodAdapter == null
                || searchEditText == null
                || storageSpinner == null
                || statusSpinner == null) {
            return;
        }

        String keyword = getSearchKeyword();
        int storageFilter = storageSpinner.getSelectedItemPosition();
        int statusFilter = statusSpinner.getSelectedItemPosition();

        // 本次统计和所有列表项共用同一个“今天”。
        Calendar localToday = Calendar.getInstance();
        long todayAsUtcMillis = getTodayAsUtcMillis(localToday);

        int nearExpiryCount = 0;
        int expiredCount = 0;
        int invalidDateCount = 0;

        displayedRows.clear();

        for (Food food : foods) {
            Long remainingDays = calculateRemainingDays(
                    food.getExpiryDate(),
                    todayAsUtcMillis
            );

            ExpiryStatus status = getExpiryStatus(remainingDays);

            // 全局统计不受搜索、筛选影响。
            switch (status) {
                case NEAR:
                    nearExpiryCount++;
                    break;
                case EXPIRED:
                    expiredCount++;
                    break;
                case INVALID:
                    invalidDateCount++;
                    break;
                default:
                    break;
            }

            boolean nameMatches = safeText(food.getName())
                    .toLowerCase(Locale.ROOT)
                    .contains(keyword);

            if (nameMatches
                    && matchesStorage(food.getStorage(), storageFilter)
                    && matchesStatus(status, statusFilter)) {
                displayedRows.add(
                        new FoodRow(food, remainingDays, status)
                );
            }
        }

        if (foods.isEmpty()) {
            emptyTextView.setText(
                    "库存还是空的\n点击下方按钮添加第一项食品"
            );
        } else {
            emptyTextView.setText(
                    "没有符合条件的食品\n请修改搜索词或筛选条件"
            );
        }

        summaryTextView.setText(
                getString(
                        R.string.inventory_summary,
                        foods.size(),
                        nearExpiryCount,
                        expiredCount,
                        displayedRows.size()
                )
        );

        updateReminder(
                nearExpiryCount,
                expiredCount,
                invalidDateCount
        );

        lastRenderedKeyword = keyword;
        lastRenderedStorage = storageFilter;
        lastRenderedStatus = statusFilter;
        lastDateKey = getDateKey(localToday);

        foodAdapter.notifyDataSetChanged();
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

        nearReminderTextView.setAlpha(nearCount > 0 ? 1.0f : 0.6f);
        expiredReminderTextView.setAlpha(expiredCount > 0 ? 1.0f : 0.6f);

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
                    + " 项日期异常，请在“全部状态”下检查并编辑。";

            if (nearCount == 0 && expiredCount == 0) {
                messageColor = COLOR_INVALID;
            }
        }

        reminderTextView.setText(message);
        reminderTextView.setTextColor(messageColor);
    }

    /**
     * 提醒快捷筛选和重置筛选共用此方法。
     */
    private void applyStatusFilter(int targetStatus) {
        updatingFilters = true;

        try {
            searchEditText.setText("");
            searchEditText.clearFocus();
            storageSpinner.setSelection(0);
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

    /**
     * 唯一的到期状态分类入口。
     */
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

    private boolean matchesStatus(ExpiryStatus status, int filter) {
        switch (filter) {
            case FILTER_NORMAL:
                return status == ExpiryStatus.NORMAL;
            case FILTER_NEAR:
                return status == ExpiryStatus.NEAR;
            case FILTER_EXPIRED:
                return status == ExpiryStatus.EXPIRED;
            default:
                // 全部状态包括日期异常记录，方便修正。
                return true;
        }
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
                        : "临期：剩余 " + row.remainingDays + " 天";
            default:
                return "正常：剩余 " + row.remainingDays + " 天";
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
        EditText expiryEditText =
                dialogView.findViewById(R.id.et_expiry_date);

        if (editingFood == null) {
            quantityEditText.setText("1");
            unitEditText.setText("个");
            storageEditText.setText("冷藏");
        } else {
            nameEditText.setText(safeText(editingFood.getName()));

            double existingQuantity = editingFood.getQuantity();
            if (Double.isNaN(existingQuantity)
                    || Double.isInfinite(existingQuantity)
                    || existingQuantity <= 0) {
                quantityEditText.setText("");
            } else {
                quantityEditText.setText(
                        formatQuantity(existingQuantity)
                );
            }

            unitEditText.setText(safeText(editingFood.getUnit()));
            storageEditText.setText(safeText(editingFood.getStorage()));
            expiryEditText.setText(safeText(editingFood.getExpiryDate()));
        }

        expiryEditText.setOnClickListener(
                v -> showDatePicker(expiryEditText)
        );

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(editingFood == null ? "添加食品" : "编辑食品")
                .setView(dialogView)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .create();

        // 显示后绑定保存事件，校验失败时不关闭表单。
        dialog.setOnShowListener(dialogInterface -> {
            Button saveButton =
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE);

            saveButton.setOnClickListener(v -> {
                String name = nameEditText.getText().toString().trim();
                String quantityText =
                        quantityEditText.getText().toString().trim();
                String unit = unitEditText.getText().toString().trim();
                String storage =
                        storageEditText.getText().toString().trim();
                String expiry =
                        expiryEditText.getText().toString().trim();

                nameEditText.setError(null);
                quantityEditText.setError(null);
                unitEditText.setError(null);
                storageEditText.setError(null);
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
                    unitEditText.setError("请输入单位，例如个、盒、kg");
                    unitEditText.requestFocus();
                    return;
                }

                if (storage.isEmpty()) {
                    storageEditText.setError("请输入存放位置");
                    storageEditText.requestFocus();
                    return;
                }

                if (expiry.isEmpty()) {
                    expiryEditText.setError("请选择到期日期");
                    showToast("请选择到期日期");
                    return;
                }

                if (parseDateStrictly(expiry) == null) {
                    expiryEditText.setError("日期格式应为 yyyy-MM-dd");
                    showToast("到期日期无效，请重新选择");
                    return;
                }

                // 允许记录已过期食品，不限制日期必须在未来。
                boolean success;

                if (editingFood == null) {
                    success = dbHelper.insertFood(
                            name,
                            quantity,
                            unit,
                            storage,
                            expiry
                    ) != -1;
                } else {
                    success = dbHelper.updateFood(
                            editingFood.getId(),
                            name,
                            quantity,
                            unit,
                            storage,
                            expiry
                    ) > 0;
                }

                if (!success) {
                    showToast("保存失败，请重试");
                    return;
                }

                showToast(
                        editingFood == null
                                ? "食品已添加"
                                : "食品已更新"
                );

                refreshFoodList();
                dialog.dismiss();
            });
        });

        dialog.show();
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
                    int deletedRows = dbHelper.deleteFood(food.getId());

                    refreshFoodList();

                    showToast(
                            deletedRows > 0
                                    ? "食品已删除"
                                    : "删除失败，请重试"
                    );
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
            initialDay = selectedCalendar.get(Calendar.DAY_OF_MONTH);
        }

        DatePickerDialog picker = new DatePickerDialog(
                this,
                (view, year, month, dayOfMonth) -> {
                    String dateText = String.format(
                            Locale.US,
                            "%04d-%02d-%02d",
                            year,
                            month + 1,
                            dayOfMonth
                    );

                    targetEditText.setText(dateText);
                    targetEditText.setError(null);
                },
                initialYear,
                initialMonth,
                initialDay
        );

        picker.show();
    }

    /**
     * 严格解析 yyyy-MM-dd。
     * 使用 UTC 表示日期，不将用户日期当作本地时间戳。
     */
    private Date parseDateStrictly(String dateText) {
        if (dateText == null
                || !dateText.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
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

    /**
     * 将设备本地今天的年月日映射到 UTC 午夜。
     */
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

    /**
     * 两个日期均以 UTC 午夜表示，因此按自然日计算，
     * 不受当前时分秒或夏令时造成的小时数变化影响。
     */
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
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    /**
     * 保存本次渲染的计算结果。
     * 列表复用时不再重新解析日期或读取当前时间。
     */
    private static class FoodRow {
        final Food food;
        final Long remainingDays;
        final ExpiryStatus status;

        FoodRow(
                Food food,
                Long remainingDays,
                ExpiryStatus status) {
            this.food = food;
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
                        .inflate(R.layout.item_food, parent, false);

                holder = new FoodViewHolder();

                holder.nameTextView =
                        convertView.findViewById(R.id.tv_food_name);
                holder.quantityTextView =
                        convertView.findViewById(R.id.tv_food_quantity);
                holder.expiryTextView =
                        convertView.findViewById(R.id.tv_food_expiry);
                holder.statusTextView =
                        convertView.findViewById(R.id.tv_food_status);

                convertView.setTag(holder);
            } else {
                holder = (FoodViewHolder) convertView.getTag();
            }

            FoodRow row = displayedRows.get(position);
            Food food = row.food;

            holder.nameTextView.setText(getFoodDisplayName(food));

            holder.quantityTextView.setText(
                    "剩余 " + formatQuantity(food.getQuantity())
                            + " " + safeText(food.getUnit())
                            + " · " + safeText(food.getStorage())
            );

            String expiryDate = safeText(food.getExpiryDate());

            holder.expiryTextView.setText(
                    "到期日期："
                            + (expiryDate.isEmpty() ? "未填写" : expiryDate)
            );

            // 每次绑定完整设置状态，避免复用导致颜色错乱。
            holder.statusTextView.setText(getStatusText(row));
            holder.statusTextView.setTextColor(
                    getStatusColor(row.status)
            );
            holder.statusTextView.setBackgroundColor(
                    getStatusBackground(row.status)
            );

            return convertView;
        }
    }

    private static class FoodViewHolder {
        TextView nameTextView;
        TextView quantityTextView;
        TextView expiryTextView;
        TextView statusTextView;
    }

    @Override
    protected void onDestroy() {
        dateCheckActive = false;
        dateCheckHandler.removeCallbacks(dateCheckTask);

        if (dbHelper != null) {
            dbHelper.close();
        }

        super.onDestroy();
    }
}