package com.symbol.kumkangpop.view.activity.field;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Menu;
import android.view.MenuItem;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.databinding.DataBindingUtil;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.andremion.floatingnavigationview.FloatingNavigationView;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;
import com.symbol.kumkangpop.R;
import com.symbol.kumkangpop.databinding.ActivityFieldPackingTagBinding;
import com.symbol.kumkangpop.model.SearchCondition;
import com.symbol.kumkangpop.model.object.Part;
import com.symbol.kumkangpop.model.object.PartSpec;
import com.symbol.kumkangpop.model.object.StockOut3Detail;
import com.symbol.kumkangpop.model.object.Users;
import com.symbol.kumkangpop.view.CommonMethod;
import com.symbol.kumkangpop.view.M110TestPrinter;
import com.symbol.kumkangpop.view.activity.BaseActivity;
import com.symbol.kumkangpop.view.adapter.FieldPackingTagAdapter;
import com.symbol.kumkangpop.viewmodel.CommonViewModel;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;

public class FieldPackingTagActivity extends BaseActivity {
    public static final String EXTRA_SCANNED_TAG = "scannedTag";

    private ActivityFieldPackingTagBinding binding;
    private FieldPackingTagAdapter adapter;
    private CommonViewModel commonViewModel;
    private FloatingNavigationView floatingNavigationView;
    private ActivityResultLauncher<Intent> resultLauncher;
    private String selectedPartCode;
    private int locationNo;
    private String customerLocationName;
    private String scanTag;
    private String itemTagToHighlight;
    private M110TestPrinter printer;
    private StockOut3Detail pendingPrintTag;
    private boolean pendingPrintIsReprint;
    private PendingTagIssue pendingTagIssue;
    private ActivityResultLauncher<String[]> bluetoothPermissionLauncher;

    private static final class PendingTagIssue {
        private final int issueType;
        private final String partCode;
        private final String partSpec;
        private final double quantity;
        private final double weight;

        private PendingTagIssue(int issueType, String partCode, String partSpec,
                                double quantity, double weight) {
            this.issueType = issueType;
            this.partCode = partCode;
            this.partSpec = partSpec;
            this.quantity = quantity;
            this.weight = weight;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        init();
    }

    private void init() {
        binding = DataBindingUtil.setContentView(this, R.layout.activity_field_packing_tag);
        adapter = new FieldPackingTagAdapter(new ArrayList<>(), this::showTagManagementDialog);
        commonViewModel = new ViewModelProvider(this).get(CommonViewModel.class);
        printer = new M110TestPrinter(this);
        bluetoothPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                    if (!result.containsValue(false)) {
                        if (pendingTagIssue != null) {
                            ensurePrinterConnectedThenIssue();
                        } else {
                            printPendingTag();
                        }
                    } else {
                        Toast.makeText(this, text("블루투스 권한을 허용해야 출력할 수 있습니다.",
                                        "Bluetooth permission is required to print."),
                                Toast.LENGTH_LONG).show();
                    }
                });

        binding.txtTitle.setText(Users.Language == 0 ? getString(R.string.menu30) : getString(R.string.menu30_eng));
        setLocalizedText();
        binding.recyclerView.setLayoutManager(new LinearLayoutManager(this));
        binding.recyclerView.setAdapter(adapter);
        setSupportActionBar(binding.toolbar);
        CommonMethod.setBar(this);
        setFloatingNavigationView();
        setResultLauncher();
        binding.btnIssueTag.setOnClickListener(v -> issueTag());
        observerViewModel();
        scanTag = getIntent().getStringExtra(EXTRA_SCANNED_TAG);
        getIssuedTagList(scanTag);
    }

    private void getIssuedTagList(String scannedTag) {
        SearchCondition sc = new SearchCondition();
        sc.ItemTag = scannedTag;
        commonViewModel.Get("GetIssuedTagList", sc);
    }

    private void issueTag() {
        String[] issueTypes = Users.Language == 0
                ? new String[]{"규격", "비규격", "스크랩"}
                : new String[]{"Standard", "Non-standard", "Scrap"};
        new AlertDialog.Builder(this)
                .setTitle(text("TAG 발행 구분 선택", "Select TAG type"))
                .setItems(issueTypes, (dialog, which) -> {
                    if (which == 0) {
                        getPartsForStandardTag();
                    } else {
                        showWeightDialog(which == 1 ? 2 : 3);
                    }
                })
                .show();
    }

    private void getPartsForStandardTag() {
        SearchCondition searchCondition = new SearchCondition();
        searchCondition.ItemTag = scanTag;
        commonViewModel.Get2("GetFieldPackingTagPart", searchCondition);
    }

    private void showPartDialog(List<Part> parts) {
        if (parts == null || parts.isEmpty()) {
            Toast.makeText(this, text("선택할 품목이 없습니다.", "There are no parts to select."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String[] partNames = new String[parts.size()];
        for (int index = 0; index < parts.size(); index++) {
            partNames[index] = parts.get(index).PartName;
        }
        new AlertDialog.Builder(this)
                .setTitle(text("품목 선택", "Select item"))
                .setItems(partNames, (dialog, which) -> getPartSpecsForStandardTag(parts.get(which)))
                .show();
    }

    private void getPartSpecsForStandardTag(Part part) {
        selectedPartCode = part.PartCode;
        SearchCondition searchCondition = new SearchCondition();
        searchCondition.ItemTag = scanTag;
        searchCondition.PartCode = selectedPartCode;
        commonViewModel.Get3("GetFieldPackingTagPartSpec", searchCondition);
    }

    private void showPartSpecDialog(List<PartSpec> partSpecs) {
        if (partSpecs == null || partSpecs.isEmpty()) {
            Toast.makeText(this, text("선택할 규격이 없습니다.", "There are no specifications to select."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String[] specs = new String[partSpecs.size()];
        for (int index = 0; index < partSpecs.size(); index++) {
            specs[index] = partSpecs.get(index).PartSpec;
        }
        new AlertDialog.Builder(this)
                .setTitle(text("규격 선택", "Select specification"))
                .setItems(specs, (dialog, which) -> showQuantityDialog(partSpecs.get(which).PartSpec))
                .show();
    }

    private void showQuantityDialog(String partSpec) {
        EditText quantityInput = new EditText(this);
        quantityInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(text("수량 입력", "Enter quantity"))
                .setView(quantityInput)
                .setNegativeButton(text("취소", "Cancel"), null)
                .setPositiveButton(text("TAG 발행", "Issue TAG"), (dialogInterface, which) -> {
                    String quantityText = quantityInput.getText().toString().trim();
                    if (quantityText.isEmpty()) {
                        Toast.makeText(this, text("수량을 입력해 주세요.", "Enter a quantity."),
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try {
                        prepareTagIssue(1, selectedPartCode, partSpec,
                                Double.parseDouble(quantityText), 0);
                    } catch (NumberFormatException exception) {
                        Toast.makeText(this, text("수량 형식이 올바르지 않습니다.",
                                "The quantity format is invalid."), Toast.LENGTH_SHORT).show();
                    }
                })
                .create();
        dialog.setOnShowListener(ignore -> {
            quantityInput.requestFocus();
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        });
        dialog.show();
    }

    private void showWeightDialog(int issueType) {
        EditText weightInput = new EditText(this);
        weightInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(text("중량 입력", "Enter weight"))
                .setView(weightInput)
                .setNegativeButton(text("취소", "Cancel"), null)
                .setPositiveButton(text("TAG 발행", "Issue TAG"), (dialogInterface, which) -> {
                    String weightText = weightInput.getText().toString().trim();
                    if (weightText.isEmpty()) {
                        Toast.makeText(this, text("중량을 입력해 주세요.", "Enter a weight."),
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try {
                        prepareTagIssue(issueType, null, null, 0, Double.parseDouble(weightText));
                    } catch (NumberFormatException exception) {
                        Toast.makeText(this, text("중량 형식이 올바르지 않습니다.",
                                "The weight format is invalid."), Toast.LENGTH_SHORT).show();
                    }
                })
                .create();
        dialog.setOnShowListener(ignore -> {
            weightInput.requestFocus();
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        });
        dialog.show();
    }

    private void prepareTagIssue(int issueType, String partCode, String partSpec, double quantity,
                                 double weight) {
        pendingTagIssue = new PendingTagIssue(issueType, partCode, partSpec, quantity, weight);
        String[] permissions = requiredBluetoothPermissions();
        if (hasAllPermissions(permissions)) {
            ensurePrinterConnectedThenIssue();
        } else {
            bluetoothPermissionLauncher.launch(permissions);
        }
    }

    private void ensurePrinterConnectedThenIssue() {
        printer.ensureConnected(new M110TestPrinter.Callback() {
            @Override
            public void onStatus(String message) {
                Toast.makeText(FieldPackingTagActivity.this, message, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onDone(boolean success, String message) {
                if (!success) {
                    pendingTagIssue = null;
                    new AlertDialog.Builder(FieldPackingTagActivity.this)
                            .setTitle(text("프린터 연결 실패", "Printer connection failed"))
                            .setMessage(text("프린터를 찾을 수 없습니다. 프린터의 전원 버튼을 확인해주시고, "
                                            + "블루투스 전원을 확인해주세요.",
                                    "Printer not found. Check that the printer is powered on and Bluetooth is enabled."))
                            .setPositiveButton(text("확인", "OK"), null)
                            .show();
                    return;
                }
                PendingTagIssue issue = pendingTagIssue;
                pendingTagIssue = null;
                issueTag(issue);
            }
        });
    }

    private void issueTag(PendingTagIssue issue) {
        if (locationNo == 0) {
            Toast.makeText(this, text("현장 정보를 찾지 못했습니다.", "Site information was not found."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        SearchCondition searchCondition = new SearchCondition();
        searchCondition.UserID = Users.UserID;
        searchCondition.LocationNo = locationNo;
        searchCondition.Type = issue.issueType;
        searchCondition.UseFlag = 1;
        searchCondition.PartCode = issue.partCode;
        searchCondition.PartSpec = issue.partSpec;
        searchCondition.ScanQty = issue.quantity;
        searchCondition.Weight = issue.weight;
        searchCondition.ServiceType = Users.ServiceType;
        commonViewModel.Get4("InsertFieldPackingTag", searchCondition);
    }

    private void setFloatingNavigationView() {
        floatingNavigationView = CommonMethod.setFloatingNavigationView(this);
    }

    private void printIssuedTag(StockOut3Detail tag) {
        printIssuedTag(tag, false);
    }

    private void printIssuedTag(StockOut3Detail tag, boolean isReprint) {
        pendingPrintTag = tag;
        pendingPrintIsReprint = isReprint;
        String[] permissions = requiredBluetoothPermissions();
        if (hasAllPermissions(permissions)) {
            printPendingTag();
        } else {
            bluetoothPermissionLauncher.launch(permissions);
        }
    }

    private void showReprintConfirmation(StockOut3Detail tag) {
        String message = text("TAG 번호: " + tag.ItemTag + "\n\n"
                        + getString(R.string.field_packing_tag_reprint_warning),
                "TAG No.: " + tag.ItemTag + "\n\n"
                        + getString(R.string.field_packing_tag_reprint_warning_eng));
        new AlertDialog.Builder(this)
                .setTitle(text(getString(R.string.field_packing_tag_reprint),
                        getString(R.string.field_packing_tag_reprint_eng)))
                .setMessage(message)
                .setPositiveButton(text(getString(R.string.field_packing_tag_confirm),
                        getString(R.string.field_packing_tag_confirm_eng)),
                        (dialog, which) -> printIssuedTag(tag, true))
                .setNegativeButton(text(getString(R.string.field_packing_tag_cancel),
                        getString(R.string.field_packing_tag_cancel_eng)), null)
                .show();
    }

    private void showTagManagementDialog(StockOut3Detail tag) {
        DecimalFormat amountFormat = new DecimalFormat("###,###.####");
        double amount = tag.Type == 1 ? tag.Qty : tag.Weight;
        String tagType = getTagTypeName(tag.Type);
        String message = Users.Language == 0
                ? getString(R.string.field_packing_tag_management_details, tag.ItemTag,
                tag.PartName, tag.PartSpec, tagType, amountFormat.format(amount))
                : getString(R.string.field_packing_tag_management_details_eng, tag.ItemTag,
                tag.PartName, tag.PartSpec, tagType, amountFormat.format(amount));
        new AlertDialog.Builder(this)
                .setTitle(text(getString(R.string.field_packing_tag_management),
                        getString(R.string.field_packing_tag_management_eng)))
                .setMessage(message)
                .setPositiveButton(text(getString(R.string.field_packing_tag_reprint),
                                getString(R.string.field_packing_tag_reprint_eng)),
                        (dialog, which) -> showReprintConfirmation(tag))
                .setNeutralButton(text(getString(R.string.field_packing_tag_cancel_tag),
                                getString(R.string.field_packing_tag_cancel_tag_eng)),
                        (dialog, which) -> showCancelConfirmation(tag))
                .setNegativeButton(text(getString(R.string.field_packing_tag_cancel),
                        getString(R.string.field_packing_tag_cancel_eng)), null)
                .show();
    }

    private void showCancelConfirmation(StockOut3Detail tag) {
        String message = text("TAG 번호: " + tag.ItemTag + "\n\n"
                        + getString(R.string.field_packing_tag_cancel_warning),
                "TAG No.: " + tag.ItemTag + "\n\n"
                        + getString(R.string.field_packing_tag_cancel_warning_eng));
        new AlertDialog.Builder(this)
                .setTitle(text(getString(R.string.field_packing_tag_cancel_tag),
                        getString(R.string.field_packing_tag_cancel_tag_eng)))
                .setMessage(message)
                .setPositiveButton(text(getString(R.string.field_packing_tag_confirm),
                        getString(R.string.field_packing_tag_confirm_eng)),
                        (dialog, which) -> cancelIssuedTag(tag))
                .setNegativeButton(text(getString(R.string.field_packing_tag_cancel),
                        getString(R.string.field_packing_tag_cancel_eng)), null)
                .show();
    }

    private String getTagTypeName(int type) {
        switch (type) {
            case 1:
                return text(getString(R.string.field_packing_tag_type_standard),
                        getString(R.string.field_packing_tag_type_standard_eng));
            case 2:
                return text(getString(R.string.field_packing_tag_type_non_standard),
                        getString(R.string.field_packing_tag_type_non_standard_eng));
            case 3:
                return text(getString(R.string.field_packing_tag_type_scrap),
                        getString(R.string.field_packing_tag_type_scrap_eng));
            default:
                return "";
        }
    }

    private void cancelIssuedTag(StockOut3Detail tag) {
        SearchCondition searchCondition = new SearchCondition();
        searchCondition.ItemTag = tag.ItemTag;
        searchCondition.UserID = Users.UserID;
        commonViewModel.Get5("CancelFieldPackingTag", searchCondition);
    }

    private void printPendingTag() {
        if (pendingPrintTag == null) {
            return;
        }
        StockOut3Detail tag = pendingPrintTag;
        boolean isReprint = pendingPrintIsReprint;
        pendingPrintTag = null;
        pendingPrintIsReprint = false;
        printer.printFieldPackingTag(tag, new M110TestPrinter.Callback() {
            @Override
            public void onStatus(String message) {
                Toast.makeText(FieldPackingTagActivity.this, message, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onDone(boolean success, String message) {
                if (success) {
                    Toast.makeText(FieldPackingTagActivity.this, message, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(FieldPackingTagActivity.this,
                            isReprint
                                    ? text("재출력에 실패했습니다. 다시 시도하세요.",
                                    "Reprinting failed. Please try again.")
                                    : text("인쇄에 실패했지만 TAG는 발행되었습니다. 재출력 하세요.",
                                    "Printing failed, but the TAG was issued. Please print it again."),
                            Toast.LENGTH_LONG).show();
                    if (!isReprint) {
                        getIssuedTagList(scanTag);
                    }
                }
            }
        });
    }

    private String[] requiredBluetoothPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return new String[]{
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
            };
        }
        return new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
    }

    private boolean hasAllPermissions(String[] permissions) {
        for (String permission : permissions) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private void setLocalizedText() {
        binding.btnIssueTag.setText(text("TAG 발행", "Issue TAG"));
        binding.txtIssuedTagList.setText(text("발행한 TAG 목록", "Issued TAG list"));
        binding.tvHeaderTagNo.setText(text("TAG번호", "TAG No."));
        binding.tvHeaderPartName.setText(text("품명", "Item"));
        binding.tvHeaderPartSpec.setText(text("규격", "Spec"));
        binding.tvHeaderQty.setText(text("수량", "Qty"));
        binding.tvHeaderWeight.setText(text("중량", "Weight"));
    }

    @Override
    protected void onResume() {
        super.onResume();
        setLocalizedText();
    }

    private String text(String korean, String english) {
        return Users.Language == 0 ? korean : english;
    }

    private void setResultLauncher() {
        resultLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    IntentResult intentResult = IntentIntegrator.parseActivityResult(
                            result.getResultCode(), result.getData());
                    if (intentResult.getContents() != null) {
                        getIssuedTagList(intentResult.getContents());
                    }
                });
    }

    @Override
    public void showFloatingNavigationView() {
        floatingNavigationView.open();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        return CommonMethod.onCreateOptionsMenu(this, menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        return CommonMethod.onOptionsItemSelected(this, item, resultLauncher, 2);
    }

    @Override
    public void getKeyInResult(String result) {
        if (!result.isEmpty()) {
            getIssuedTagList(result);
        }
    }

    private void observerViewModel() {
        commonViewModel.data.observe(this, data -> {
            if (data != null) {
                locationNo = data.IntResult;
                customerLocationName = data.StrResult2;
                showIssuedTagList(data.StockOut3DetailList);
            } else {
                showServerConnectionError();
            }
        });

        commonViewModel.errorMsg.observe(this, errorMessage -> {
            if (errorMessage != null) {
                showErrorMessage(errorMessage);
            }
        });

        commonViewModel.loading.observe(this, isLoading -> {
            if (isLoading != null && isLoading) {
                progressON();
            } else {
                progressOFF2();
            }
        });

        commonViewModel.data2.observe(this, data -> {
            showPartDialog(data.PartList);
        });
        commonViewModel.data3.observe(this, data -> {
            showPartSpecDialog(data.PartSpecList);
        });
        commonViewModel.data4.observe(this, result -> {

            if(!result.StrResult.equals("")){
                itemTagToHighlight = result.StrResult;
                Toast.makeText(this, text("TAG가 발행되었습니다.", "TAG has been issued."),
                        Toast.LENGTH_SHORT).show();
            }
            getIssuedTagList(scanTag);
        });
        commonViewModel.data5.observe(this, result -> {
            Toast.makeText(this, text("TAG가 취소되었습니다.", "TAG has been cancelled."),
                    Toast.LENGTH_SHORT).show();
            getIssuedTagList(scanTag);
        });
        commonViewModel.errorMsg5.observe(this, errorMessage -> {
            if (errorMessage != null) {
                Toast.makeText(this, text("TAG 취소에 실패했습니다. 서버 오류를 확인해 주세요.",
                                "TAG cancellation failed. Please check the server error."),
                        Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showServerConnectionError() {
        android.widget.Toast.makeText(this,
                Users.Language == 0 ? "서버 연결 오류" : "Server connection error",
                android.widget.Toast.LENGTH_SHORT).show();
        Users.SoundManager.playSound(0, 2, 3);
        finish();
    }

    private void showErrorMessage(String errorMessage) {
        android.widget.Toast.makeText(this, errorMessage, android.widget.Toast.LENGTH_SHORT).show();
        Users.SoundManager.playSound(0, 2, 3);
        finish();
    }

    public void showIssuedTagList(ArrayList<StockOut3Detail> issuedTags) {
        if (!issuedTags.isEmpty()) {
            //StockOut3Detail firstIssuedTag = issuedTags.get(0);
            binding.txtIssuedTagList.setText(customerLocationName);
        }
        adapter.updateAdapter(issuedTags, itemTagToHighlight);
        if (itemTagToHighlight != null) {
            for (StockOut3Detail issuedTag : issuedTags) {
                if (itemTagToHighlight.equals(issuedTag.ItemTag)) {
                    printIssuedTag(issuedTag);
                    break;
                }
            }
        }
        itemTagToHighlight = null;
    }
}
