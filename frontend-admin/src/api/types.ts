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
  customerType?: string
  firstChannelId?: string
  firstCampaignId?: string
  doNotDisturb?: boolean
}

export interface CrmChannel {
  id: string
  parentId: string
  channelLevel: number
  channelCode: string
  channelName: string
  channelType: string
  status: string
  createdAt?: string
}

export interface CrmCampaign {
  id: string
  storeId: string
  campaignCode: string
  campaignName: string
  channelId: string
  startAt?: string
  endAt?: string
  budgetCents: string
  actualCostCents: string
  status: string
  createdAt?: string
}

export interface CrmLead {
  id: string
  storeId: string
  leadNo: string
  customerId?: string
  customerName: string
  mobile?: string
  channelId: string
  campaignId?: string
  intentionVehicleSkuId?: string
  intentionLevel?: string
  ownerUserId: string
  status: string
  isGroupDuplicate: boolean
  nextFollowAt?: string
  convertedOrderId?: string
  lostReason?: string
  createdAt?: string
}

export interface CrmDuplicateCandidate {
  storeId: string
  ownerUserId: string
  status: string
  maskedMobile: string
  kind: string
}

export interface CrmLeadFollowUp {
  id: string
  leadId: string
  operatorId: string
  followType: string
  content: string
  nextFollowAt?: string
  createdAt?: string
}

export interface CrmLeadView {
  lead: CrmLead
  maskedMobile: string
  duplicates: CrmDuplicateCandidate[]
  followUps: CrmLeadFollowUp[]
}

export interface CrmCareRule {
  id: string
  storeId: string
  brandId?: string
  fuelType: string
  careType: string
  triggerMonths?: number
  triggerKm?: number
  advanceDays: number
  autoTouchChannelsJson?: string
  msgTemplateCode?: string
  freqLimitDays: number
  status: string
}

export interface CrmCareTask {
  id: string
  storeId: string
  taskNo: string
  ruleId?: string
  careType: string
  cycleKey: string
  customerId: string
  customerVehicleId: string
  vin: string
  dueDate: string
  assigneeUserId?: string
  status: string
  followResult?: string
  appointmentId?: string
  completedAt?: string
  createdAt?: string
}

export interface CrmTouchLog {
  id: string
  storeId: string
  careTaskId?: string
  customerId: string
  channel: string
  templateCode?: string
  contentSummary?: string
  sendStatus: string
  extMsgId?: string
  failReason?: string
  sentAt?: string
  createdAt?: string
}

export interface CrmAppointment {
  id: string
  storeId: string
  apptNo: string
  careTaskId?: string
  customerId: string
  customerVehicleId: string
  vin: string
  plateNo?: string
  serviceAdvisorId?: string
  apptTime: string
  serviceType: string
  remark?: string
  status: string
  receptionId?: string
  createdAt?: string
}

export interface CrmRoiRow {
  channelId?: string
  campaignId?: string
  name: string
  leadCount: number
  testDriveCount: number
  orderCount: number
  conversionRate?: number | string | null
  cplCents?: string | null
  cacCents?: string | null
  actualCostCents: string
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
  origWorkOrder?: AftWorkOrder | null
  reworkOrders?: AftWorkOrder[]
  reversals?: Array<Record<string, unknown>>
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

export interface ApprovalInstance {
  instanceId: string
  status: string
  bizType: string
  bizId: string
  bizNo?: string
  title: string
  summary?: Record<string, unknown> | string
  currentStep: number
  totalSteps: number
  applicantId: string
  createdAt?: string
  finishedAt?: string
  cancelReason?: string
  tasks: ApprovalTask[]
}

export interface ApprovalPage {
  items: ApprovalInstance[]
  total: number
  page: number
  size: number
}

export interface AftTransferOrder {
  id: string
  transfer_no: string
  from_store_id: string
  to_store_id: string
  status: string
  total_cost_cents: string
  created_at: string
}

export interface AftStocktakeOrder {
  id: string
  stocktake_no: string
  warehouse_id: string
  scope_type: string
  is_blind: boolean
  total_diff_cost_cents: string
  status: string
  created_at: string
}
