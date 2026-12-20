package com.example.coursedesign;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.SimpleAdapter;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.math.BigDecimal;
import java.text.ParseException;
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

    private static final int NEAR_EXPIRY_DAYS = 3;
    private static final long MILLIS_PER_DAY =
            24L * 60L * 60L * 1000L;

    private FoodDbHelper dbHelper;

    private ListView foodListView;
    private TextView summaryTextView;

    private final List<Food> foods = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main);

        dbHelper = new FoodDbHelper(this);

        foodListView = findViewById(R.id.list_food);
        summaryTextView = findViewById(R.id.tv_summary);

        TextView emptyTextView = findViewById(R.id.tv_empty);
        Button addButton = findViewById(R.id.btn_add_food);

        foodListView.setEmptyView(emptyTextView);

        addButton.setOnClickListener(v -> showAddFoodDialog());

        foodListView.setOnItemLongClickListener(
                (parent, view, position, id) -> {

                    Food food = foods.get(position);
                    showDeleteDialog(food);

                    return true;
                }
        );
    }

    @Override
    protected void onResume() {
        super.onResume();

        // 返回页面时刷新，临期状态也会重新计算。
        refreshFoodList();
    }

    private void refreshFoodList() {

        foods.clear();
        foods.addAll(dbHelper.getAllFoods());

        List<Map<String, String>> rows = new ArrayList<>();

        int nearExpiryCount = 0;
        int expiredCount = 0;

        for (Food food : foods) {

            Long remainingDays =
                    calculateRemainingDays(food.getExpiryDate());

            String status;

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

            String quantityText = BigDecimal
                    .valueOf(food.getQuantity())
                    .stripTrailingZeros()
                    .toPlainString();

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
                "共 " + foods.size() + " 项"
                        + " · 临期 " + nearExpiryCount + " 项"
                        + " · 已过期 " + expiredCount + " 项"
        );
    }

    private void showAddFoodDialog() {

        View dialogView = getLayoutInflater().inflate(
                R.layout.dialog_add_food,
                null
        );

        EditText nameEditText =
                dialogView.findViewById(R.id.et_food_name);

        EditText quantityEditText =
                dialogView.findViewById(R.id.et_food_quantity);

        EditText unitEditText =
                dialogView.findViewById(R.id.et_food_unit);

        EditText storageEditText =
                dialogView.findViewById(R.id.et_food_storage);

        EditText expiryEditText =
                dialogView.findViewById(R.id.et_food_expiry);

        quantityEditText.setText("1");
        unitEditText.setText("个");
        storageEditText.setText("冷藏");

        expiryEditText.setOnClickListener(v ->
                showDatePicker(expiryEditText)
        );

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("添加食品")
                .setView(dialogView)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", null)
                .create();

        // 在对话框显示后设置保存按钮监听，
        // 这样输入错误时不会自动关闭对话框。
        dialog.setOnShowListener(dialogInterface -> {

            Button saveButton =
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE);

            saveButton.setOnClickListener(v -> {

                String name =
                        nameEditText.getText().toString().trim();

                String quantityInput =
                        quantityEditText.getText().toString().trim();

                String unit =
                        unitEditText.getText().toString().trim();

                String storage =
                        storageEditText.getText().toString().trim();

                String expiry =
                        expiryEditText.getText().toString().trim();

                if (name.isEmpty()) {
                    nameEditText.setError("请输入食品名称");
                    nameEditText.requestFocus();
                    return;
                }

                double quantity;

                try {
                    quantity = Double.parseDouble(quantityInput);
                } catch (NumberFormatException e) {
                    quantityEditText.setError("请输入有效数量");
                    quantityEditText.requestFocus();
                    return;
                }

                if (Double.isNaN(quantity)
                        || Double.isInfinite(quantity)
                        || quantity <= 0) {

                    quantityEditText.setError("数量必须大于 0");
                    quantityEditText.requestFocus();
                    return;
                }

                if (unit.isEmpty()) {
                    unitEditText.setError("请输入单位");
                    unitEditText.requestFocus();
                    return;
                }

                if (storage.isEmpty()) {
                    storageEditText.setError("请输入存放位置");
                    storageEditText.requestFocus();
                    return;
                }

                if (expiry.isEmpty()) {
                    Toast.makeText(
                            MainActivity.this,
                            "请选择到期日期",
                            Toast.LENGTH_SHORT
                    ).show();
                    return;
                }

                long result = dbHelper.insertFood(
                        name,
                        quantity,
                        unit,
                        storage,
                        expiry
                );

                if (result == -1) {
                    Toast.makeText(
                            MainActivity.this,
                            "保存失败，请重试",
                            Toast.LENGTH_SHORT
                    ).show();
                    return;
                }

                Toast.makeText(
                        MainActivity.this,
                        "食品已添加",
                        Toast.LENGTH_SHORT
                ).show();

                refreshFoodList();
                dialog.dismiss();
            });
        });

        dialog.show();
    }

    private void showDatePicker(EditText targetEditText) {

        Calendar calendar = Calendar.getInstance();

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
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
        );

        picker.show();
    }

    private void showDeleteDialog(Food food) {

        new AlertDialog.Builder(this)
                .setTitle("删除食品")
                .setMessage(
                        "确定删除“" + food.getName() + "”吗？"
                                + "\n第一版删除后无法恢复。"
                )
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (dialog, which) -> {

                    int deletedRows =
                            dbHelper.deleteFood(food.getId());

                    if (deletedRows > 0) {
                        Toast.makeText(
                                MainActivity.this,
                                "已删除",
                                Toast.LENGTH_SHORT
                        ).show();
                    } else {
                        Toast.makeText(
                                MainActivity.this,
                                "未找到该记录，请刷新后重试",
                                Toast.LENGTH_SHORT
                        ).show();
                    }

                    refreshFoodList();
                })
                .show();
    }

    private Long calculateRemainingDays(String expiryDate) {

        // 先取得用户所在时区的“今天”。
        SimpleDateFormat localFormatter =
                new SimpleDateFormat("yyyy-MM-dd", Locale.US);

        String todayText = localFormatter.format(new Date());

        // 将两个“日期”统一映射到 UTC 的午夜再相减，
        // 避免夏令时造成一天不等于 24 小时的问题。
        // 这里处理的是日期，不是食品实际到期时刻。
        SimpleDateFormat dateOnlyFormatter =
                new SimpleDateFormat("yyyy-MM-dd", Locale.US);

        dateOnlyFormatter.setLenient(false);
        dateOnlyFormatter.setTimeZone(
                TimeZone.getTimeZone("UTC")
        );

        try {

            Date today = dateOnlyFormatter.parse(todayText);
            Date expiry = dateOnlyFormatter.parse(expiryDate);

            if (today == null || expiry == null) {
                return null;
            }

            return (expiry.getTime() - today.getTime())
                    / MILLIS_PER_DAY;

        } catch (ParseException e) {
            return null;
        }
    }

    @Override
    protected void onDestroy() {

        if (dbHelper != null) {
            dbHelper.close();
        }

        super.onDestroy();
    }
}