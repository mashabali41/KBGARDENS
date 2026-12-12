package com.kbgardens.data.model;

/**
 * Represents a residential or commercial plot along streets St#1 to St#11
 * in KB Gardens (Khuda Bakhsh Housing Project).
 */
public class Plot {

    public static final String STATUS_OCCUPIED = "OCCUPIED";
    public static final String STATUS_VACANT = "VACANT";
    public static final String STATUS_FOR_SALE = "FOR_SALE";
    public static final String STATUS_AVAILABLE_FOR_SALE = "AVAILABLE_FOR_SALE";

    private String id;
    private String plotNumber;
    private String street;
    private String dimensions;
    private double areaMarla;
    private String status;
    private String residentUid;
    private String residentName;
    private double salePricePkr;
    private String saleNotes;

    /** Required empty constructor for Firestore deserialization. */
    public Plot() {
    }

    public Plot(
            String id,
            String plotNumber,
            String street,
            String dimensions,
            double areaMarla,
            String status,
            String residentUid,
            String residentName
    ) {
        this.id = id;
        this.plotNumber = plotNumber;
        this.street = street;
        this.dimensions = dimensions;
        this.areaMarla = areaMarla;
        this.status = status;
        this.residentUid = residentUid;
        this.residentName = residentName;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getPlotNumber() {
        return plotNumber;
    }

    public void setPlotNumber(String plotNumber) {
        this.plotNumber = plotNumber;
    }

    public String getStreet() {
        return street;
    }

    public void setStreet(String street) {
        this.street = street;
    }

    public String getDimensions() {
        return dimensions;
    }

    public void setDimensions(String dimensions) {
        this.dimensions = dimensions;
    }

    public double getAreaMarla() {
        return areaMarla;
    }

    public void setAreaMarla(double areaMarla) {
        this.areaMarla = areaMarla;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getResidentUid() {
        return residentUid;
    }

    public void setResidentUid(String residentUid) {
        this.residentUid = residentUid;
    }

    public String getResidentName() {
        return residentName;
    }

    public void setResidentName(String residentName) {
        this.residentName = residentName;
    }

    public double getSalePricePkr() {
        return salePricePkr;
    }

    public void setSalePricePkr(double salePricePkr) {
        this.salePricePkr = salePricePkr;
    }

    public String getSaleNotes() {
        return saleNotes;
    }

    public void setSaleNotes(String saleNotes) {
        this.saleNotes = saleNotes;
    }
}
