package com.example.coursedesign;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.SimpleAdapter;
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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

public class MainActivity extends AppCompatActivity {

    // 今天到期及剩余 1～3 天的食品归为临期。
    private static final int NEAR_EXPIRY_DAYS = 3;

    private static final long MILLIS_PER_DAY =
            24L * 60L * 60L * 1000L;

    private FoodDbHelper dbHelper;

    private ListView foodListView;
    private TextView summaryTextView;
    private TextView emptyTextView;

    private EditText searchEditText;
    private Spinner storageSpinner;
    private Spinner statusSpinner;

    // 数据库中的全部食品，用于库存统计。
    private final List<Food> foods = new ArrayList<>();

    // 当前搜索和筛选条件下显示的食品。
    // 点击列表时必须从这个集合中取数据。
    private final List<Food> displayedFoods = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main);

        dbHelper = new FoodDbHelper(this);

        foodListView = findViewById(R.id.list_food);
        summaryTextView = findViewById(R.id.tv_summary);
        emptyTextView = findViewById(R.id.tv_empty);

        searchEditText = findViewById(R.id.et_search);
        storageSpinner = findViewById(R.id.spinner_storage);
        statusSpinner = findViewById(R.id.spinner_status);

        Button addButton = findViewById(R.id.btn_add_food);

        foodListView.setEmptyView(emptyTextView);

        setupFilters();

        addButton.setOnClickListener(v -> showAddFoodDialog());

        foodListView.setOnItemClickListener(
                (parent, view, position, id) -> {

                    if (position < 0
                            || position >= displayedFoods.size()) {
                        return;
                    }

                    Food food = displayedFoods.get(position);
                    showFoodActionsDialog(food);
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

                // 直接筛选已加载的数据，避免每次输入都查询数据库。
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

        // 返回页面时重新加载库存并计算到期状态。
        refreshFoodList();
    }

    /**
     * 初始化存放位置和到期状态筛选器。
     */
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
                    public void onNothingSelected(
                            AdapterView<?> parent) {
                    }
                };

        storageSpinner.setOnItemSelectedListener(listener);
        statusSpinner.setOnItemSelectedListener(listener);
    }

    /**
     * 从数据库重新读取全部食品。
     */
    private void refreshFoodList() {

        if (dbHelper == null) {
            return;
        }

        foods.clear();
        foods.addAll(dbHelper.getAllFoods());

        renderFoodList();
    }

    /**
     * 根据搜索词和筛选条件显示食品，同时更新全局库存统计。
     */
    private void renderFoodList() {

        if (searchEditText == null
                || storageSpinner == null
                || statusSpinner == null
                || foodListView == null
                || summaryTextView == null
                || emptyTextView == null) {
            return;
        }

        String keyword = searchEditText
                .getText()
                .toString()
                .trim()
                .toLowerCase(Locale.ROOT);

        int storageFilter =
                storageSpinner.getSelectedItemPosition();

        int statusFilter =
                statusSpinner.getSelectedItemPosition();

        displayedFoods.clear();

        List<Map<String, String>> rows = new ArrayList<>();

        int nearExpiryCount = 0;
        int expiredCount = 0;

        for (Food food : foods) {

            Long remainingDays =
                    calculateRemainingDays(food.getExpiryDate());

            String status;

            // 统计针对全部库存，而不是仅针对筛选结果。
            if (remainingDays == null) {

                status = "日期异常，请检查记录";

            } else if (remainingDays < 0) {

                expiredCount++;
                status = "已过期 " + (-remainingDays) + " 天";

            } else if (remainingDays == 0) {

                nearExpiryCount++;
                status = "今天到期";

            } else if (remainingDays <= NEAR_EXPIRY_DAYS) {

                nearExpiryCount++;
                status = "临期：剩余 " + remainingDays + " 天";

            } else {

                status = "剩余 " + remainingDays + " 天";
            }

            boolean nameMatches = food.getName()
                    .toLowerCase(Locale.ROOT)
                    .contains(keyword);

            boolean storageMatches =
                    matchesStorage(
                            food.getStorage(),
                            storageFilter
                    );

            boolean statusMatches =
                    matchesStatus(
                            remainingDays,
                            statusFilter
                    );

            if (!nameMatches
                    || !storageMatches
                    || !statusMatches) {
                continue;
            }

            displayedFoods.add(food);

            String quantityText =
                    formatQuantity(food.getQuantity());

            Map<String, String> row = new HashMap<>();

            row.put("title", food.getName());

            row.put(
                    "detail",
                    "剩余 " + quantityText + " " + food.getUnit()
                            + " · " + food.getStorage()
                            + "\n到期：" + food.getExpiryDate()
                            + " · " + status
            );

            rows.add(row);
        }

        boolean hasActiveFilter =
                !keyword.isEmpty()
                        || storageFilter > 0
                        || statusFilter > 0;

        if (foods.isEmpty()) {

            emptyTextView.setText(
                    "库存还是空的\n点击下方按钮添加第一项食品"
            );

        } else if (hasActiveFilter) {

            emptyTextView.setText(
                    "没有符合条件的食品\n请修改搜索词或筛选条件"
            );

        } else {

            emptyTextView.setText("暂无食品");
        }

        SimpleAdapter adapter = new SimpleAdapter(
                this,
                rows,
                android.R.layout.simple_list_item_2,
                new String[]{"title", "detail"},
                new int[]{
                        android.R.id.text1,
                        android.R.id.text2
                }
        );

        foodListView.setAdapter(adapter);

        summaryTextView.setText(
                getString(
                        R.string.inventory_summary,
                        foods.size(),
                        nearExpiryCount,
                        expiredCount,
                        displayedFoods.size()
                )
        );
    }

    /**
     * 判断食品是否符合存放位置筛选。
     */
    private boolean matchesStorage(String storage, int filter) {

        String normalizedStorage =
                storage == null ? "" : storage.trim();

        switch (filter) {

            case 1:
                return "冷藏".equals(normalizedStorage);

            case 2:
                return "冷冻".equals(normalizedStorage);

            case 3:
                return "常温".equals(normalizedStorage);

            case 4:
                return !"冷藏".equals(normalizedStorage)
                        && !"冷冻".equals(normalizedStorage)
                        && !"常温".equals(normalizedStorage);

            default:
                return true;
        }
    }

    /**
     * 判断食品是否符合到期状态筛选。
     */
    private boolean matchesStatus(Long remainingDays, int filter) {

        // 全部状态也显示日期异常的数据，方便编辑修正。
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

    /**
     * 添加食品入口。
     */
    private void showAddFoodDialog() {
        showFoodFormDialog(null);
    }

    /**
     * 添加和编辑共用的食品表单。
     *
     * editingFood 为 null：添加食品。
     * editingFood 不为 null：编辑已有食品。
     */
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
                .setTitle(
                        editingFood == null
                                ? "添加食品"
                                : "编辑食品"
                )
                .setView(dialogView)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .create();

        // 在显示后设置保存监听，避免校验失败时对话框自动关闭。
        dialog.setOnShowListener(dialogInterface -> {

            Button saveButton =
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE);

            saveButton.setOnClickListener(v -> {

                String name = nameEditText
                        .getText()
                        .toString()
                        .trim();

                String quantityText = quantityEditText
                        .getText()
                        .toString()
                        .trim();

                String unit = unitEditText
                        .getText()
                        .toString()
                        .trim();

                String storage = storageEditText
                        .getText()
                        .toString()
                        .trim();

                String expiry = expiryEditText
                        .getText()
                        .toString()
                        .trim();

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

                    quantityEditText.setError("数量必须是大于 0 的有效数字");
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

                    Toast.makeText(
                            MainActivity.this,
                            "请选择到期日期",
                            Toast.LENGTH_SHORT
                    ).show();

                    return;
                }

                if (parseDateStrictly(expiry) == null) {

                    expiryEditText.setError("日期格式应为 yyyy-MM-dd");

                    Toast.makeText(
                            MainActivity.this,
                            "到期日期无效，请重新选择",
                            Toast.LENGTH_SHORT
                    ).show();

                    return;
                }

                boolean success;

                if (editingFood == null) {

                    long result = dbHelper.insertFood(
                            name,
                            quantity,
                            unit,
                            storage,
                            expiry
                    );

                    success = result != -1;

                } else {

                    int updatedRows = dbHelper.updateFood(
                            editingFood.getId(),
                            name,
                            quantity,
                            unit,
                            storage,
                            expiry
                    );

                    success = updatedRows > 0;
                }

                if (!success) {

                    Toast.makeText(
                            MainActivity.this,
                            "保存失败，请重试",
                            Toast.LENGTH_SHORT
                    ).show();

                    return;
                }

                Toast.makeText(
                        MainActivity.this,
                        editingFood == null
                                ? "食品已添加"
                                : "食品已更新",
                        Toast.LENGTH_SHORT
                ).show();

                refreshFoodList();
                dialog.dismiss();
            });
        });

        dialog.show();
    }

    /**
     * 点击食品后显示操作菜单。
     */
    private void showFoodActionsDialog(Food food) {

        String[] actions = {
                "编辑食品",
                "删除食品"
        };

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

    /**
     * 删除食品前进行二次确认。
     */
    private void showDeleteDialog(Food food) {

        new AlertDialog.Builder(this)
                .setTitle("删除食品")
                .setMessage(
                        "确定删除“" + food.getName()
                                + "”吗？删除后无法恢复。"
                )
                .setPositiveButton("删除", (dialog, which) -> {

                    // 不依赖 deleteFood 的返回类型。
                    dbHelper.deleteFood(food.getId());

                    refreshFoodList();

                    boolean stillExists = false;

                    for (Food currentFood : foods) {

                        if (currentFood.getId() == food.getId()) {
                            stillExists = true;
                            break;
                        }
                    }

                    Toast.makeText(
                            MainActivity.this,
                            stillExists
                                    ? "删除失败，请重试"
                                    : "食品已删除",
                            Toast.LENGTH_SHORT
                    ).show();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /**
     * 显示日期选择器。
     * 编辑时默认定位到食品原来的到期日期。
     */
    private void showDatePicker(EditText targetEditText) {

        Calendar calendar = Calendar.getInstance();

        int initialYear = calendar.get(Calendar.YEAR);
        int initialMonth = calendar.get(Calendar.MONTH);
        int initialDay = calendar.get(Calendar.DAY_OF_MONTH);

        String currentDate = targetEditText
                .getText()
                .toString()
                .trim();

        Date selectedDate = parseDateStrictly(currentDate);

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

    /**
     * 严格解析 yyyy-MM-dd 日期。
     *
     * 使用 UTC 表示日期，方便按自然日计算，
     * 避免夏令时导致一天不是 24 小时的问题。
     */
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

    /**
     * 计算到期日期与设备本地今天之间的自然日差。
     *
     * 返回值：
     * 大于 0：还有多少天到期。
     * 等于 0：今天到期。
     * 小于 0：已经过期。
     * null：日期无效。
     */
    private Long calculateRemainingDays(String expiryDate) {

        Date expiry = parseDateStrictly(expiryDate);

        if (expiry == null) {
            return null;
        }

        // 先获取设备本地的年月日。
        Calendar localToday = Calendar.getInstance();

        // 再把相同的年月日放到 UTC 午夜，以自然日计算差值。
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

    /**
     * 去除数量末尾多余的小数零。
     * 例如：2.0 显示为 2，2.50 显示为 2.5。
     */
    private String formatQuantity(double quantity) {

        return BigDecimal.valueOf(quantity)
                .stripTrailingZeros()
                .toPlainString();
    }

    @Override
    protected void onDestroy() {

        if (dbHelper != null) {
            dbHelper.close();
        }

        super.onDestroy();
    }
}