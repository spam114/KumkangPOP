package com.symbol.kumkangpop.view.activity.field;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.databinding.DataBindingUtil;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.andremion.floatingnavigationview.FloatingNavigationView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;
import com.symbol.kumkangpop.R;
import com.symbol.kumkangpop.databinding.ActivityFieldAluminumFormReturnBinding;
import com.symbol.kumkangpop.model.SearchCondition;
import com.symbol.kumkangpop.model.object.StockOut3Detail;
import com.symbol.kumkangpop.model.object.Users;
import com.symbol.kumkangpop.view.CommonMethod;
import com.symbol.kumkangpop.view.activity.BaseActivity;
import com.symbol.kumkangpop.view.adapter.FieldAluminumFormReturnAdapter;
import com.symbol.kumkangpop.viewmodel.CommonViewModel;

import java.util.ArrayList;

public class FieldAluminumFormReturnActivity extends BaseActivity {
    private ActivityFieldAluminumFormReturnBinding binding;
    private FieldAluminumFormReturnAdapter adapter;
    private CommonViewModel commonViewModel;
    private FloatingNavigationView floatingNavigationView;
    private ActivityResultLauncher<Intent> resultLauncher;
    private String itemTagToHighlight;
    private PendingAction pendingAction = PendingAction.NONE;

    private enum PendingAction {
        NONE,
        RETURN,
        DELETE
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        init();
    }

    private void init() {
        binding = DataBindingUtil.setContentView(this, R.layout.activity_field_aluminum_form_return);
        commonViewModel = new ViewModelProvider(this).get(CommonViewModel.class);
        adapter = new FieldAluminumFormReturnAdapter(new ArrayList<>(), this::showDeleteDialog);
        binding.recyclerView.setLayoutManager(new LinearLayoutManager(this));
        binding.recyclerView.setAdapter(adapter);
        binding.txtTitle.setText(Users.Language == 0 ? R.string.menu31 : R.string.menu31_eng);
        setLocalizedText();
        setSupportActionBar(binding.toolbar);
        CommonMethod.setBar(this);
        floatingNavigationView = CommonMethod.setFloatingNavigationView(this);
        setResultLauncher();
        observeViewModel();
        getReturnList();
    }

    private void setLocalizedText() {
        binding.txtGuide.setText(text("회수할 알폼 TAG를 스캔해 주세요.", "Scan the aluminum form TAG to return."));
        binding.tvHeaderTagNo.setText(text("TAG번호", "TAG No."));
        binding.tvHeaderPartName.setText(text("품명", "Item"));
        binding.tvHeaderPartSpec.setText(text("규격", "Spec"));
        binding.tvHeaderQty.setText(text("수량/중량", "Qty/Weight"));
    }

    private void getReturnList() {
        SearchCondition condition = new SearchCondition();
        //condition.UserID = Users.UserID;

        condition.BusinessClassCode = Users.BusinessClassCode;
        condition.StockInType = 1;
        condition.ItemTag = "";

        // Dedicated placeholder endpoint until the field aluminum-form return API is deployed.
        commonViewModel.Get("GetFieldAluminumFormReturnList", condition);
    }

    private void returnAluminumForm(String scannedTag) {
        String itemTag = scannedTag.split("\\r\\n|\\n|\\r", 2)[0].trim();
        if (itemTag.isEmpty()) {
            return;
        }

        SearchCondition condition = new SearchCondition();
        condition.UserID = Users.UserID;
        condition.ItemTag = itemTag;
        condition.BusinessClassCode = Users.BusinessClassCode;
        condition.ServiceType = Users.ServiceType;

        itemTagToHighlight = itemTag;
        pendingAction = PendingAction.RETURN;
        // Dedicated placeholder endpoint until the field aluminum-form return API is deployed.
        commonViewModel.Get2("InsertStockIn", condition);
    }

    private void showDeleteDialog(StockOut3Detail item) {
        String itemInfo = "\n\nTAG: " + item.ItemTag
                + "\n" + text("품명", "Item") + ": " + item.PartName
                + "\n" + text("규격", "Spec") + ": " + item.PartSpec;
        new AlertDialog.Builder(this)
                .setTitle(text("알폼 회수 삭제", "Delete Aluminum Form Return"))
                .setMessage(text("다음 회수 정보를 삭제하시겠습니까?", "Delete the following return information?")
                        + itemInfo)
                .setNegativeButton(text("취소", "Cancel"), null)
                .setPositiveButton(text("삭제", "Delete"), (dialog, which) -> deleteAluminumFormReturn(item))
                .show();
    }

    private void deleteAluminumFormReturn(StockOut3Detail item) {
        SearchCondition condition = new SearchCondition();
        condition.UserID = Users.UserID;
        condition.ItemTag = item.ItemTag;
        condition.BusinessClassCode = Users.BusinessClassCode;
        condition.ServiceType = Users.ServiceType;
        condition.StockInNo = item.StockInNo;

        pendingAction = PendingAction.DELETE;
        commonViewModel.Get3("DeleteFieldAluminumFormReturn", condition);
    }

    private void observeViewModel() {
        commonViewModel.data.observe(this, data -> {
            if (data != null) {
                adapter.updateAdapter(data.StockOut3DetailList, itemTagToHighlight);
                itemTagToHighlight = null;
            } else {
                showServerError();
            }
        });
        commonViewModel.data2.observe(this, data -> {
            if (data != null) {
                pendingAction = PendingAction.NONE;
                Toast.makeText(this, text("회수 등록되었습니다.", "Return registered."),
                        Toast.LENGTH_SHORT).show();
                getReturnList();
            } else {
                showPendingActionError();
            }
        });
        commonViewModel.data3.observe(this, data -> {
            if (data != null) {
                pendingAction = PendingAction.NONE;
                Toast.makeText(this, text("회수 정보가 삭제되었습니다.", "Return information deleted."),
                        Toast.LENGTH_SHORT).show();
                getReturnList();
            } else {
                showPendingActionError();
            }
        });
        commonViewModel.errorMsg.observe(this, errorMessage -> {
            if (errorMessage != null) {
                pendingAction = PendingAction.NONE;
                itemTagToHighlight = null;
                Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show();
            }
        });
        commonViewModel.loadError.observe(this, hasError -> {
            if (Boolean.TRUE.equals(hasError)) {
                if (pendingAction != PendingAction.NONE) {
                    showPendingActionError();
                } else {
                    showServerError();
                }
            }
        });
        commonViewModel.loading.observe(this, isLoading -> {
            if (Boolean.TRUE.equals(isLoading)) {
                progressON();
            } else {
                progressOFF2();
            }
        });
    }

    private void showPendingActionError() {
        PendingAction failedAction = pendingAction;
        pendingAction = PendingAction.NONE;
        itemTagToHighlight = null;
        Toast.makeText(this,
                failedAction == PendingAction.DELETE
                        ? text("회수 정보 삭제에 실패했습니다.", "Failed to delete return information.")
                        : text("회수 등록에 실패했습니다.", "Return registration failed."),
                Toast.LENGTH_SHORT).show();
        Users.SoundManager.playSound(0, 2, 3);
    }

    private void showServerError() {
        Toast.makeText(this, text("서버 연결 오류", "Server connection error"), Toast.LENGTH_SHORT).show();
        Users.SoundManager.playSound(0, 2, 3);
    }

    private void setResultLauncher() {
        resultLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(), result -> {
                    IntentResult scanResult = IntentIntegrator.parseActivityResult(
                            result.getResultCode(), result.getData());
                    if (scanResult.getContents() != null) {
                        returnAluminumForm(scanResult.getContents());
                    }
                });
    }

    private void startScan() {
        IntentIntegrator scanner = new IntentIntegrator(this);
        scanner.setBeepEnabled(false);
        scanner.setPrompt(getString(R.string.qr_state_common));
        scanner.setOrientationLocked(true);
        scanner.setRequestCode(7);
        resultLauncher.launch(scanner.createScanIntent());
    }

    @Override
    public void showFloatingNavigationView() {
        floatingNavigationView.open();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        return CommonMethod.onCreateOptionsMenu2(this, menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.itemKeyboard) {
            showNumericTagDialog();
            return true;
        }
        return CommonMethod.onOptionsItemSelected(this, item, resultLauncher, 2);
    }

    private void showNumericTagDialog() {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_key_in2, null);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(dialogView).create();
        dialog.setCanceledOnTouchOutside(false);

        TextView title = dialogView.findViewById(R.id.tvTitle);
        TextInputLayout inputLayout = dialogView.findViewById(R.id.textInputLayout);
        TextInputEditText tagInput = dialogView.findViewById(R.id.edtTagNo);
        TextView okButton = dialogView.findViewById(R.id.btnOK);
        TextView cancelButton = dialogView.findViewById(R.id.btnCancel);
        title.setText(text("TAG번호 입력", "Enter TAG number"));
        inputLayout.setHint(text("TAG 번호 (숫자만)", "TAG No (digits only)"));
        tagInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        tagInput.setKeyListener(DigitsKeyListener.getInstance("0123456789"));
        okButton.setText(text("확인", "OK"));
        cancelButton.setText(text("닫기", "Cancel"));
        okButton.setOnClickListener(view -> {
            String tagNo = tagInput.getText().toString();
            if (tagNo.isEmpty()) {
                tagInput.setError(text("TAG 번호를 입력해 주세요.", "Please enter TAG number."));
                return;
            }
            getKeyInResult(tagNo);
            dialog.dismiss();
        });
        cancelButton.setOnClickListener(view -> dialog.dismiss());
        dialog.show();
    }

    @Override
    public void getKeyInResult(String result) {
        if (!result.matches("[0-9]+")) {
            Toast.makeText(this, text("TAG 번호는 숫자만 입력해 주세요.",
                    "Please enter digits only for the TAG number."), Toast.LENGTH_SHORT).show();
            return;
        }
        returnAluminumForm("LT-" + result);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            startScan();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private String text(String korean, String english) {
        return Users.Language == 0 ? korean : english;
    }
}
