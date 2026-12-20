export interface AccountIdentity {
  platform: string;
  externalId: string;
  username: string | null;
}

export interface AccountRole {
  scope: string;
  roleId: string;
}

export interface AccountRecord {
  id: string;
  nickname: string | null;
  createdAt: number | string;
  links: AccountIdentity[];
  roles: AccountRole[];
}

export interface ServerRecord {
  id: string;
  name: string;
  online: boolean;
  platform: string | null;
  [property: string]: any;
}

export interface ChannelRecord {
  serverId: string | null;
  channelId: string;
  displayName: string;
  reference: string;
}

export interface SelectOption {
  value: string;
  label: string;
}

export interface OverviewData {
  accounts: AccountRecord[];
  servers: ServerRecord[];
  channels: ChannelRecord[];
  roles: Array<string | SelectOption>;
  discordChannels: unknown[];
  discordRoles: unknown[];
  centralServerId: string;
  centralServerName: string;
  [property: string]: any;
}

interface AdminPanelState {
  accountRows: AccountRecord[];
  overviewData: OverviewData | null;
  selectedServerId: string | null;
  selectedLinkUserId: string;
  resourceFormSequence: number;
  resourceDrafts: Set<string>;
}

export const state: AdminPanelState = {
  accountRows: [],
  overviewData: null,
  selectedServerId: null,
  selectedLinkUserId: "",
  resourceFormSequence: 0,
  resourceDrafts: new Set<string>()
};