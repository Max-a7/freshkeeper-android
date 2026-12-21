package com.example.coursedesign;

import android.app.DatePickerDialog;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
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

import android.os.Handler;
import android.os.Looper;

public class MainActivity extends AppCompatActivity {

    // 今天到期以及未来 1～3 天到期的食品归为临期。
    private static final int NEAR_EXPIRY_DAYS = 3;

    private static final long MILLIS_PER_DAY =
            24L * 60L * 60L * 1000L;

    // 仅在首页处于前台时检查日期变化。
    private static final long DATE_CHECK_INTERVAL_MS = 30_000L;

    private final Handler dateCheckHandler =
            new Handler(Looper.getMainLooper());

    private boolean dateCheckActive = false;
    private String lastDateKey = "";

    private final Runnable dateCheckTask = new Runnable() {
        @Override
        public void run() {
            if (!dateCheckActive) {
                return;
            }

            String currentDateKey = getCurrentDateKey();

            if (!currentDateKey.equals(lastDateKey)) {
                lastDateKey = currentDateKey;
                refreshFoodList();
            }

            dateCheckHandler.postDelayed(
                    this,
                    DATE_CHECK_INTERVAL_MS
            );
        }
    };

    private static final int COLOR_NORMAL = Color.rgb(36, 75, 53);
    private static final int COLOR_NEAR = Color.rgb(148, 78, 0);
    private static final int COLOR_EXPIRED = Color.rgb(176, 38, 38);
    private static final int COLOR_INVALID = Color.rgb(96, 70, 133);

    private static final int BACKGROUND_NORMAL = Color.rgb(228, 239, 227);
    private static final int BACKGROUND_NEAR = Color.rgb(255, 241, 219);
    private static final int BACKGROUND_EXPIRED = Color.rgb(255, 231, 231);
    private static final int BACKGROUND_INVALID = Color.rgb(239, 232, 248);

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

    // 当前显示的食品。点击列表时必须从此集合取出记录。
    private final List<Food> displayedFoods = new ArrayList<>();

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

        resetFiltersButton.setOnClickListener(
                v -> resetFilters()
        );

        foodAdapter = new FoodListAdapter();
        foodListView.setAdapter(foodAdapter);
        foodListView.setEmptyView(emptyTextView);

        setupFilters();

        addButton.setOnClickListener(v -> showFoodFormDialog(null));

        // 点击提醒时清空其他条件，确保能看到该状态下的全部食品。
        nearReminderTextView.setOnClickListener(
                v -> applyReminderFilter(2)
        );

        expiredReminderTextView.setOnClickListener(
                v -> applyReminderFilter(3)
        );

        foodListView.setOnItemClickListener(
                (parent, view, position, id) -> {
                    if (position >= 0 && position < displayedFoods.size()) {
                        showFoodActionsDialog(displayedFoods.get(position));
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
                renderFoodList();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();

        lastDateKey = getCurrentDateKey();
        refreshFoodList();

        // 防止重复添加检查任务。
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
                        renderFoodList();
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {
                    }
                };

        storageSpinner.setOnItemSelectedListener(listener);
        statusSpinner.setOnItemSelectedListener(listener);
    }

    private void refreshFoodList() {
        if (dbHelper == null) {
            return;
        }

        foods.clear();

        // 数据库已按 expiry_date ASC, _id DESC 排序。
        // 后续筛选不会改变这个顺序。
        foods.addAll(dbHelper.getAllFoods());

        renderFoodList();
    }

    private void renderFoodList() {
        if (foodAdapter == null
                || searchEditText == null
                || storageSpinner == null
                || statusSpinner == null) {
            return;
        }

        String keyword = searchEditText.getText()
                .toString()
                .trim()
                .toLowerCase(Locale.ROOT);

        int storageFilter = storageSpinner.getSelectedItemPosition();
        int statusFilter = statusSpinner.getSelectedItemPosition();

        int nearExpiryCount = 0;
        int expiredCount = 0;
        int invalidDateCount = 0;

        displayedFoods.clear();

        for (Food food : foods) {
            Long remainingDays =
                    calculateRemainingDays(food.getExpiryDate());

            // 全局统计不受搜索和筛选条件影响。
            if (remainingDays == null) {
                invalidDateCount++;
            } else if (remainingDays < 0) {
                expiredCount++;
            } else if (remainingDays <= NEAR_EXPIRY_DAYS) {
                nearExpiryCount++;
            }

            boolean nameMatches = food.getName()
                    .toLowerCase(Locale.ROOT)
                    .contains(keyword);

            if (nameMatches
                    && matchesStorage(food.getStorage(), storageFilter)
                    && matchesStatus(remainingDays, statusFilter)) {
                displayedFoods.add(food);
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
                        displayedFoods.size()
                )
        );

        updateReminder(
                nearExpiryCount,
                expiredCount,
                invalidDateCount
        );

        foodAdapter.notifyDataSetChanged();
    }

    private String getCurrentDateKey() {
        Calendar now = Calendar.getInstance();

        return now.getTimeZone().getID()
                + "|"
                + now.get(Calendar.YEAR)
                + "-"
                + (now.get(Calendar.MONTH) + 1)
                + "-"
                + now.get(Calendar.DAY_OF_MONTH);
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

    private void applyReminderFilter(int targetStatus) {
        searchEditText.setText("");
        searchEditText.clearFocus();

        storageSpinner.setSelection(0);
        statusSpinner.setSelection(targetStatus);

        hideKeyboard();
        renderFoodList();
        foodListView.setSelection(0);
    }

    private void resetFilters() {
        searchEditText.setText("");
        searchEditText.clearFocus();

        storageSpinner.setSelection(0);
        statusSpinner.setSelection(0);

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
        String normalized = storage == null ? "" : storage.trim();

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

    private boolean matchesStatus(Long remainingDays, int filter) {
        if (filter <= 0) {
            return true;
        }

        if (remainingDays == null) {
            return false;
        }

        switch (filter) {
            case 1:
                return remainingDays > NEAR_EXPIRY_DAYS;
            case 2:
                return remainingDays >= 0
                        && remainingDays <= NEAR_EXPIRY_DAYS;
            case 3:
                return remainingDays < 0;
            default:
                return true;
        }
    }

    private String getStatusText(Long remainingDays) {
        if (remainingDays == null) {
            return "日期异常，请编辑检查";
        }
        if (remainingDays < 0) {
            return "已过期 " + (-remainingDays) + " 天";
        }
        if (remainingDays == 0) {
            return "临期：今天到期";
        }
        if (remainingDays <= NEAR_EXPIRY_DAYS) {
            return "临期：剩余 " + remainingDays + " 天";
        }
        return "正常：剩余 " + remainingDays + " 天";
    }

    private int getStatusColor(Long remainingDays) {
        if (remainingDays == null) {
            return COLOR_INVALID;
        }
        if (remainingDays < 0) {
            return COLOR_EXPIRED;
        }
        if (remainingDays <= NEAR_EXPIRY_DAYS) {
            return COLOR_NEAR;
        }
        return COLOR_NORMAL;
    }

    private int getStatusBackground(Long remainingDays) {
        if (remainingDays == null) {
            return BACKGROUND_INVALID;
        }
        if (remainingDays < 0) {
            return BACKGROUND_EXPIRED;
        }
        if (remainingDays <= NEAR_EXPIRY_DAYS) {
            return BACKGROUND_NEAR;
        }
        return BACKGROUND_NORMAL;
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
            nameEditText.setText(editingFood.getName());
            quantityEditText.setText(
                    formatQuantity(editingFood.getQuantity())
            );
            unitEditText.setText(editingFood.getUnit());
            storageEditText.setText(editingFood.getStorage());
            expiryEditText.setText(editingFood.getExpiryDate());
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
                        editingFood == null ? "食品已添加" : "食品已更新"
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
                .setTitle(food.getName())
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
                        "确定删除“" + food.getName()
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
                    TimeZone.getTimeZone("UTC")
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

    private Date parseDateStrictly(String dateText) {
        if (dateText == null
                || !dateText.matches("\\d{4}-\\d{2}-\\d{2}")) {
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

    private Long calculateRemainingDays(String expiryDate) {
        Date expiry = parseDateStrictly(expiryDate);

        if (expiry == null) {
            return null;
        }

        Calendar localToday = Calendar.getInstance();

        // 将本地今天的年月日映射到 UTC 午夜，
        // 以自然日计算差值，避免夏令时导致的小时数偏差。
        Calendar todayAsUtc = Calendar.getInstance(
                TimeZone.getTimeZone("UTC")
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

        return (expiry.getTime() - todayAsUtc.getTimeInMillis())
                / MILLIS_PER_DAY;
    }

    private String formatQuantity(double quantity) {
        if (Double.isNaN(quantity) || Double.isInfinite(quantity)) {
            return "数量异常";
        }

        return BigDecimal.valueOf(quantity)
                .stripTrailingZeros()
                .toPlainString();
    }

    private void showToast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    /**
     * 自定义食品列表适配器。
     * 每次绑定都设置完整状态，避免列表复用造成颜色错乱。
     */
    private class FoodListAdapter extends BaseAdapter {

        @Override
        public int getCount() {
            return displayedFoods.size();
        }

        @Override
        public Food getItem(int position) {
            return displayedFoods.get(position);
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

            Food food = getItem(position);
            Long remainingDays =
                    calculateRemainingDays(food.getExpiryDate());

            holder.nameTextView.setText(food.getName());

            holder.quantityTextView.setText(
                    "剩余 " + formatQuantity(food.getQuantity())
                            + " " + food.getUnit()
                            + " · " + food.getStorage()
            );

            holder.expiryTextView.setText(
                    "到期日期：" + food.getExpiryDate()
            );

            holder.statusTextView.setText(getStatusText(remainingDays));
            holder.statusTextView.setTextColor(
                    getStatusColor(remainingDays)
            );
            holder.statusTextView.setBackgroundColor(
                    getStatusBackground(remainingDays)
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