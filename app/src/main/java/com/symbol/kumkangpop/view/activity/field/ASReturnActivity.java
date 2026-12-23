package com.symbol.kumkangpop.view.activity.field;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.databinding.DataBindingUtil;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.andremion.floatingnavigationview.FloatingNavigationView;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;
import com.symbol.kumkangpop.R;
import com.symbol.kumkangpop.databinding.ActivityAsReturnBinding;
import com.symbol.kumkangpop.model.SearchCondition;
import com.symbol.kumkangpop.model.object.Users;
import com.symbol.kumkangpop.view.CommonMethod;
import com.symbol.kumkangpop.view.MC3300X;
import com.symbol.kumkangpop.view.activity.BaseActivity;
import com.symbol.kumkangpop.view.adapter.ASReturnAdapter;
import com.symbol.kumkangpop.viewmodel.CommonViewModel;

import java.util.ArrayList;

public class ASReturnActivity extends BaseActivity {
    public static final String EXTRA_AS_INBOUND = "asInbound";

    ActivityAsReturnBinding binding;
    ASReturnAdapter adapter;
    CommonViewModel commonViewModel;
    private ActivityResultLauncher<Intent> resultLauncher;//QR ResultLauncher
    private FloatingNavigationView mFloatingNavigationView;
    MC3300X mc3300X;
    private boolean receiverRegistered;
    private boolean isASReturnRegistration;
    private boolean isASReturnDeletion;
    private boolean isASInbound;
    private String registeringItemTag;
    private String itemTagToHighlight;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        init();
    }

    private void init() {
        binding = DataBindingUtil.setContentView(this, R.layout.activity_as_return);
        isASInbound = getIntent().getBooleanExtra(EXTRA_AS_INBOUND, false);
        commonViewModel = new ViewModelProvider(this).get(CommonViewModel.class);
        SetMC3300X();
        setView();
        setBar();
        setListener();
        setFloatingNavigationView();
        setResultLauncher();
        adapter = new ASReturnAdapter(new ArrayList<>(), this, resultLauncher, commonViewModel, () -> isASReturnDeletion = true, isASInbound);
        observerViewModel();
        binding.recyclerView.setLayoutManager(new LinearLayoutManager(this));
        binding.recyclerView.setAdapter(adapter);
        GetBusinessClassDataAll();
    }

    private void setView() {
        binding.txtTitle.setText(Users.Language == 0
                ? getString(isASInbound ? R.string.menu29 : R.string.menu27)
                : getString(isASInbound ? R.string.menu29_eng : R.string.menu27_eng));

        if (Users.Language == 1) {
            binding.textView24.setText("Company");//사업장
            binding.textView51.setText(isASInbound ? "Please scan the TAG to receive." : "Please scan the TAG to collect.");
            binding.textViewWorkDate.setText("TAG NO");
            binding.textViewWorkDate3.setText("Part");
            binding.textViewWorkDate4.setText("Spec");
            binding.textViewWorkDate5.setText("Qty");
            binding.textViewWorkDate6.setText("StockoutNo");
        } else if (isASInbound) {
            binding.textView51.setText("입고할 TAG를 스캔해 주세요.");
        }
    }

    private void GetBusinessClassDataAll() {
        SearchCondition sc = new SearchCondition();
        commonViewModel.Get("GetBusinessClassDataAll", sc);
    }

    private void GetMainData(String itemTag) {
        SearchCondition sc = new SearchCondition();
        int businessClassCode = 0;
        try {
            businessClassCode = Integer.parseInt(binding.comboBusiness.getText().toString().split("-")[0]);
        } catch (Exception et) {
            Users.SoundManager.playSound(0, 2, 3);//에러
            return;
        }
        sc.BusinessClassCode = businessClassCode;
        sc.Status = 1;
        sc.ItemTag = itemTag;
        sc.UserID = isASInbound ? "-1" : Users.UserID;
        commonViewModel.Get2("GetASReturnData", sc);
    }

    public void observerViewModel() {

        /*barcodeConvertPrintViewModel.data2.observe(this, result -> {
            if (result != null) {
                Toast.makeText(this, result.Result, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "서버 연결 오류", Toast.LENGTH_SHORT).show();
            }
        });*/

        /*//에러메시지
        barcodeConvertPrintViewModel.errorMsg.observe(this, models -> {
            if (models != null) {
                Toast.makeText(this, models, Toast.LENGTH_SHORT).show();
                progressOFF2();
            }
        });*/

        /*barcodeConvertPrintViewModel.loading.observe(this, isLoading -> {
            if (isLoading != null) {
                if (isLoading) {//로딩중
                    startProgress();
                } else {//로딩끝
                    progressOFF2();
                }
            }
        });*/

        commonViewModel.data.observe(this, data -> {
            if (data != null) {
                String[] items = new String[data.BusinessClassList.size()];
                String initBusiness = "";
                for (int i = 0; i < items.length; i++) {
                    items[i] = (int) data.BusinessClassList.get(i).BusinessClassCode + "-" + data.BusinessClassList.get(i).CompanyName.replace("금강공업(주)", "");
                    if (Users.BusinessClassCode == data.BusinessClassList.get(i).BusinessClassCode) {
                        initBusiness = items[i];
                    }
                }

                ArrayAdapter<String> itemAdapter = new ArrayAdapter<>(this, R.layout.item_list, items);
                binding.comboBusiness.setAdapter(itemAdapter);
                binding.comboBusiness.setInputType(0);
                binding.comboBusiness.setText(initBusiness, false);

                GetMainData("");

                /*binding.recyclerView.setVisibility(View.VISIBLE);
                // 어뎁터가 리스트를 수정한다.
                adapter.updateAdapter(data.PackingList);*/
            } else {
                Toast.makeText(this, Users.Language == 0 ? "서버 연결 오류" : "Server connection error", Toast.LENGTH_SHORT).show();
                Users.SoundManager.playSound(0, 2, 3);//에러
                finish();
            }
        });

        commonViewModel.data2.observe(this, data -> {
            if (data != null) {
                String highlightedItemTag = itemTagToHighlight != null ? itemTagToHighlight : data.StrResult;
                itemTagToHighlight = null;
                adapter.updateAdapter(data.StockOut3DetailList, highlightedItemTag);
            } else {
                Toast.makeText(this, Users.Language == 0 ? "서버 연결 오류" : "Server connection error", Toast.LENGTH_SHORT).show();
                Users.SoundManager.playSound(0, 2, 3);//에러
            }
        });

        commonViewModel.data3.observe(this, data -> {
            if (data != null) {
                if (isASReturnRegistration) {
                    isASReturnRegistration = false;
                    itemTagToHighlight = registeringItemTag;
                    registeringItemTag = null;
                    Toast.makeText(this, Users.Language == 0 ? "등록되었습니다." : "Registration completed.", Toast.LENGTH_SHORT).show();
                    GetMainData("");
                    return;
                }
                if (isASReturnDeletion) {
                    isASReturnDeletion = false;
                    Toast.makeText(this, Users.Language == 0 ? "삭제되었습니다." : "Deletion completed.", Toast.LENGTH_SHORT).show();
                    GetMainData("");
                    return;
                }
                GetMainData(data.StrResult);
            } else {
                if (isASReturnRegistration) {
                    isASReturnRegistration = false;
                    registeringItemTag = null;
                    itemTagToHighlight = null;
                    Toast.makeText(this, Users.Language == 0 ? "등록에 실패했습니다." : "Registration failed.", Toast.LENGTH_SHORT).show();
                    GetMainData("");
                }
                if (isASReturnDeletion) {
                    isASReturnDeletion = false;
                    Toast.makeText(this, Users.Language == 0 ? "삭제에 실패했습니다." : "Deletion failed.", Toast.LENGTH_SHORT).show();
                    GetMainData("");
                }
                Toast.makeText(this, Users.Language == 0 ? "서버 연결 오류" : "Server connection error", Toast.LENGTH_SHORT).show();
                Users.SoundManager.playSound(0, 2, 3);//에러
            }
        });

        //에러메시지
        commonViewModel.errorMsg.observe(this, models -> {
            if (models != null) {
                if (isASReturnRegistration) {
                    isASReturnRegistration = false;
                    registeringItemTag = null;
                    itemTagToHighlight = null;
                    String message = models.isEmpty()
                            ? (Users.Language == 0 ? "등록에 실패했습니다." : "Registration failed.")
                            : models;
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                    GetMainData("");
                } else if (isASReturnDeletion) {
                    isASReturnDeletion = false;
                    String message = models.isEmpty()
                            ? (Users.Language == 0 ? "삭제에 실패했습니다." : "Deletion failed.")
                            : models;
                    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
                    GetMainData("");
                } else {
                    Toast.makeText(this, models, Toast.LENGTH_SHORT).show();
                }
                Users.SoundManager.playSound(0, 2, 3);//에러
                progressOFF2();
            }
        });

        commonViewModel.loadError.observe(this, hasError -> {
            if (Boolean.TRUE.equals(hasError) && isASReturnRegistration) {
                isASReturnRegistration = false;
                registeringItemTag = null;
                itemTagToHighlight = null;
                Toast.makeText(this, Users.Language == 0 ? "등록에 실패했습니다." : "Registration failed.", Toast.LENGTH_SHORT).show();
                Users.SoundManager.playSound(0, 2, 3);//에러
                GetMainData("");
            } else if (Boolean.TRUE.equals(hasError) && isASReturnDeletion) {
                isASReturnDeletion = false;
                Toast.makeText(this, Users.Language == 0 ? "삭제에 실패했습니다." : "Deletion failed.", Toast.LENGTH_SHORT).show();
                Users.SoundManager.playSound(0, 2, 3);//에러
                GetMainData("");
            }
        });

        commonViewModel.loading.observe(this, isLoading -> {
            if (isLoading != null) {
                if (isLoading) {//로딩중
                    startProgress();
                } else {//로딩끝
                    progressOFF2();
                }
            }
        });
    }

    private void setListener() {
        /**
         * forfilter
         */
        /*binding.edtInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                adapter.getFilter().filter(s);
            }

            @Override
            public void afterTextChanged(Editable s) {

            }
        });*/

        binding.comboBusiness.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                GetMainData("");
            }
        });
    }

    private void InsertASReturn(String itemTag) {
        itemTag = itemTag.split("\\r\\n|\\n|\\r", 2)[0].trim();

        SearchCondition sc = new SearchCondition();
        int businessClassCode = 0;
        try {
            businessClassCode = Integer.parseInt(binding.comboBusiness.getText().toString().split("-")[0]);
        } catch (Exception et) {
            Users.SoundManager.playSound(0, 2, 3);//에러
            return;
        }
        sc.BusinessClassCode = businessClassCode;
        sc.ItemTag = itemTag;
        sc.Status = isASInbound ? 2 : 1;
        sc.UserID = Users.UserID;
        isASReturnRegistration = true;
        registeringItemTag = itemTag;
        commonViewModel.Get3("InsertASReturn", sc);
    }

    /**
     * 공통 시작
     */
    public void showFloatingNavigationView() {
        mFloatingNavigationView.open();
    }

    private void setFloatingNavigationView() {
        mFloatingNavigationView = CommonMethod.setFloatingNavigationView(this);
    }

    private void setBar() {
        setSupportActionBar(binding.toolbar);
        CommonMethod.setBar(this);
    }

    private void startProgress() {
        Handler handler = new Handler();
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                progressOFF2();
            }
        }, 5000);
        progressON(Users.Language == 0 ? "로딩 중..." : "Loading...", handler);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        return CommonMethod.onCreateOptionsMenu2(this, menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        return CommonMethod.onOptionsItemSelected(this, item, resultLauncher, 2);
    }

    ActivityResultLauncher<Intent> activityResultLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                //result.getResultCode()를 통하여 결과값 확인
                if (result.getResultCode() == RESULT_OK) {
                    //ToDo
                }
                if (result.getResultCode() == RESULT_CANCELED) {
                    //ToDo
                }
            }
    );

    /**
     * 스캔 인식
     */
    private void setResultLauncher() {
        resultLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                new ActivityResultCallback<ActivityResult>() {
                    @Override
                    public void onActivityResult(ActivityResult result) {

                        /**
                         * QR코드 시작
                         */
                        IntentResult intentResult = IntentIntegrator.parseActivityResult(result.getResultCode(), result.getData());
                        if (intentResult.getContents() != null) {
                            String scanResult = intentResult.getContents();
                            //scanResult = result.getContents();
                            InsertASReturn(scanResult);
                            return;
                        }
                        /**
                         * QR코드 끝
                         */
                        if (result.getResultCode() == 100) {
                            GetMainData("");
                        }
                    }
                });
    }
    public void getKeyInResult(String result) {
        if (result.equals(""))
            return;
        InsertASReturn(result);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_VOLUME_UP:
                IntentIntegrator intentIntegrator = new IntentIntegrator(this);
                intentIntegrator.setBeepEnabled(false);//바코드 인식시 소리 off
                //intentIntegrator.setBeepEnabled(true);//바코드 인식시 소리 on
                intentIntegrator.setPrompt(this.getString(R.string.qr_state_common));
                intentIntegrator.setOrientationLocked(true);
                // intentIntegrator.setCaptureActivity(QRReaderActivityStockOutMaster.class);
                //intentIntegrator.initiateScan();
                intentIntegrator.setRequestCode(7);
                resultLauncher.launch(intentIntegrator.createScanIntent());
                return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void SetMC3300X() {
        this.mc3300X = new MC3300X(this);
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mc3300GetReceiver, new IntentFilter("mycustombroadcast"), RECEIVER_EXPORTED);
            registerReceiver(mc3300GetReceiver, new IntentFilter("scan.rcv.message"), RECEIVER_EXPORTED);
        } else {
            registerReceiver(mc3300GetReceiver, new IntentFilter("mycustombroadcast"));
            registerReceiver(mc3300GetReceiver, new IntentFilter("scan.rcv.message"));
        }
        receiverRegistered = true;
        mc3300X.registerReceivers();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (receiverRegistered) {
            mc3300X.unRegisterReceivers();
            unregisterReceiver(mc3300GetReceiver);
            receiverRegistered = false;
        }
    }

    BroadcastReceiver mc3300GetReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            Bundle bundle = intent.getExtras();
            String result = "";
            if (intent.getAction().equals("mycustombroadcast")) {
                result = bundle.getString("mcx3300result");
            } else if (intent.getAction().equals("scan.rcv.message")) {
                result = bundle.getString("barcodeData");
            }
            if (result.equals(""))
                return;
            InsertASReturn(result);
        }
    };

    /**
     * 공통 끝
     */
}
