package com.symbol.kumkangpop.model.object;

import java.util.ArrayList;

public class Common {
    public String ErrorCheck = "";
    public ArrayList<StockIn> StockInList;
    public ArrayList<WoPartHist> WoPartHistList;
    public ArrayList<NumConvertData> NumConvertDataList;
    public ArrayList<SalesOrder> SalesOrderList;
    public ArrayList<CheckTag> CheckTagList;
    public ArrayList<HoData> HoList;
    public ArrayList<Packing> PackingList;
    public ArrayList<BusinessClass> BusinessClassList;
    public ArrayList<Container> ContainerList;
    public ArrayList<StockOut> StockOutList;
    public String StrResult;
    public String StrResult2;
    public int IntResult;
    public boolean BoolResult;
    public ScanResult ScanResult;
    public ScanResult2 ScanResult2;
    public ArrayList<ItemTag> ItemTagList;
    public ArrayList<Dept> DeptList;
    public ArrayList<Customer> CustomerList;
    public ArrayList<Area> AreaList;
    public ArrayList<StockOutDetail> StockOutDetailList;
    public ArrayList<ScanListViewItem2> ScanListViewItem2List;
    public ArrayList<Bundle> BundleList;
    public ArrayList<StockOut3Detail> StockOut3DetailList;
    public ArrayList<Location> LocationList;
    public ArrayList<Worder> WorderList;
    public ArrayList<ProdProcess> ProdProcessList;
    public ArrayList<Part> PartList;
    public ArrayList<PartSpec> PartSpecList;
    public ArrayList<Zones> ZoneList;
    public ArrayList<InventorySurvey> InventorySurveyList;
    public int SeqNo;//재고조사 회차 -1 이면 현재기준 가능한 회차가 셋팅이 되어있지 않다는 뜻
}
