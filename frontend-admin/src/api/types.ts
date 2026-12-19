export interface SessionUser {
  tenantId: string
  userId: string
  userName: string
  storeId: string
  storeName: string
  allowedStores: string[]
  roles: string[]
}

export interface VehicleSku {
  id: string
  spuId: string
  skuCode: string
  skuName: string
  modelYear: number
  fuelType: string
  trimName: string
  msrpCents: string
  status: string
}

export interface Customer {
  id: string
  customerNo: string
  customerName: string
  mobile: string
}

export interface VehicleUnit {
  id: string
  storeId: string
  vin: string
  vehicleSkuId: string
  purchasePriceCents: string
  certStatus: string
  status: string
  damageStatus: string
  pdiStatus: string
  lockExpireAt?: string
  inboundAt?: string
  version: number
}

export interface PurchaseOrder {
  id: string
  poNo: string
  supplierName: string
  totalAmountCents: string
  status: string
  createdAt: string
}

export interface SalesOrder {
  id: string
  orderNo: string
  customerId: string
  salesConsultantId: string
  vehicleUnitId: string
  vin: string
  vehicleSalePriceCents: string
  paidAmountCents: string
  status: string
  orderMode?: string
  paymentMethod?: string
  financeApprovalFileId?: string
  createdAt: string
  deliveredAt?: string
}

export interface SalesOrderItem {
  id: string
  itemType: string
  itemName: string
  amountCents: string
  gift: boolean
}

export interface Receivable {
  id: string
  arNo: string
  bizType: string
  bizId: string
  payerName: string
  feeCategory: string
  receivableCents: string
  receivedCents: string
  status: string
}

export interface SalesOrderDetail {
  order: SalesOrder
  items: SalesOrderItem[]
  receivables: Receivable[]
  vehicle?: VehicleUnit | null
  specialDelivery?: {
    instanceId: string
    approved: boolean
    exceptionTypes: string[]
  } | null
}

export interface PaymentOrder {
  id: string
  payOrderNo: string
  arId: string
  bizId: string
  payChannel: string
  amountCents: string
  status: string
  voucherNote?: string
  createdAt: string
}

export interface DeliveryResult {
  order: SalesOrder
  vehicle: VehicleUnit
  receivable: Receivable
  customerVehicleId: string
}

export interface CustomerVehicle {
  id: string
  vin: string
  customerId: string
  vehicleSkuId?: string
  brandName?: string
  modelName?: string
  sourceType: string
  soldStoreId: string
  soldOrderId: string
  deliveredAt: string
}
