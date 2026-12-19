export interface SessionUser {
  tenantId: string
  userId: string
  userName: string
  storeId: string
  storeName: string
  allowedStores: string[]
  roles: string[]
  tenantName?: string
  tenantLogoUrl?: string | null
  tenantThemeColor?: string | null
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
    status?: string
    exceptionTypes: string[]
    tasks?: ApprovalTask[]
  } | null
}

export interface ApprovalTask {
  id: string
  instanceId: string
  stepNo: number
  roleCode?: string
  roleName?: string
  action: string
  assigneeUserId?: string
  comment?: string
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
  receivables: Receivable[]
  customerVehicleId: string
  margin?: {
    deliveryPeriod: string
    revenueCents: string
    deliverySnapshotCostCents: string
    dynamicCostCents: string
    snapshotGrossMarginCents: string
    dynamicGrossMarginCents: string
  }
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

export interface AftReception {
  id: string
  receptionNo: string
  customerId: string
  customerVehicleId: string
  vin: string
  plateNo?: string
  serviceAdvisorId: string
  mileageKm?: number
  fuelLevelPct?: number
  customerComplaint?: string
  status: string
  createdAt: string
}

export interface AftWorkOrder {
  id: string
  woNo: string
  receptionId?: string
  customerId: string
  customerVehicleId: string
  vin: string
  plateNo?: string
  repairType: string
  isWaitingParts: boolean
  hasPendingAddendum: boolean
  claimDocFileId?: string
  laborTotalCents: string
  partTotalCents: string
  discountCents: string
  discountApprovalId?: string
  receivableTotalCents: string
  paidTotalCents: string
  status: string
  qcBy?: string
  qcAt?: string
  settledAt?: string
  closedAt?: string
  createdAt: string
}

export interface AftWorkOrderLabor {
  id: string
  woId: string
  laborCode: string
  laborName: string
  stdHours: number
  hourPriceCents: string
  discountCents: string
  amountCents: string
  payerType: string
  payerId?: string
  isAddendum: boolean
  addendumConfirmed: boolean
  technicianId?: string
  status: string
}

export interface AftWorkOrderPart {
  id: string
  woId: string
  partSkuId: string
  partCode: string
  partName: string
  reqQty: number
  issuedQty: number
  returnedQty: number
  salePriceCents: string
  fifoCostTotalCents: string
  amountCents: string
  payerType: string
  payerId?: string
  isAddendum: boolean
  addendumConfirmed: boolean
}

export interface AftContract {
  id: string
  contractNo: string
  contractType: string
  signStatus: string
  provider: string
  signedAt?: string
}

export interface AftApprovalResult {
  instanceId: string
  approved: boolean
  status: string
  tasks: { id: string; stepNo: number; roleCode?: string; roleName?: string; action: string }[]
}

export interface AftStockView {
  stockId: string
  warehouseId: string
  partSkuId: string
  onHandQty: number
  availableQty: number
  totalCostCents: string
  partCode: string
  partName: string
}

export interface AftStockTxn {
  id: string
  batch_id: string
  txn_type: string
  direction: string
  qty: number
  unit_cost_cents: string
  total_cost_cents: string
  balance_after_qty: number
  biz_line_id?: string
  ref_txn_id?: string
  created_at: string
}

export interface AftWorkOrderDetail {
  workOrder: AftWorkOrder
  reception?: AftReception | null
  labors: AftWorkOrderLabor[]
  parts: AftWorkOrderPart[]
  receivables: Receivable[]
  contracts: AftContract[]
  discountApproval?: AftApprovalResult | null
  stockTxns: AftStockTxn[]
  stock: AftStockView[]
}

export interface AftLaborCatalogItem {
  laborCode: string
  laborName: string
  stdHours: number
  hourPriceCents: string
}

export interface AftBatchView {
  batchId: string
  batchNo: string
  remainingQty: number
  unitCostCents: string
  sourceType: string
  receivedAt: string
}
