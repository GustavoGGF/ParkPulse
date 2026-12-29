package com.parkpulse.web;

import com.parkpulse.domain.CustomConnectorAuthType;
import com.parkpulse.domain.CustomConnectorCategory;
import com.parkpulse.domain.CustomConnectorProtocol;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** DTO de formulário para criação, edição e teste de conectores customizados. */
public class CustomConnectorForm {

    private Long id;

    @NotBlank(message = "Informe a chave única do conector.")
    @Pattern(regexp = "^[A-Za-z0-9_]{2,48}$", message = "Use apenas letras, números e underline (2 a 48 caracteres).")
    private String sourceKey = "";

    @NotBlank(message = "Informe o nome de exibição.")
    @Size(max = 120)
    private String displayName = "";

    @NotNull
    private CustomConnectorCategory category = CustomConnectorCategory.OTHER;

    @Size(max = 500)
    private String description = "";

    private boolean enabled;

    @NotNull
    private CustomConnectorProtocol protocol = CustomConnectorProtocol.REST;

    @NotNull
    private CustomConnectorAuthType authType = CustomConnectorAuthType.NONE;

    @Size(max = 500)
    private String externalUrlTemplate = "";

    @Min(500)
    @Max(60000)
    private int connectTimeoutMs = 5000;

    @Min(500)
    @Max(120000)
    private int readTimeoutMs = 15000;

    private boolean trustAllCerts;

    // REST
    private String restBaseUrl = "";
    private String restEndpointPath = "";
    private String restHttpMethod = "GET";
    private String restQueryParamsText = "";
    private String restHeadersText = "";
    private String restRequestBody = "";
    private String restPaginationType = "NONE";
    private String restPageParam = "page";
    private String restSizeParam = "size";
    private int restStartPage = 1;
    private String restOffsetParam = "offset";
    private String restCursorPath = "";
    private String restCursorParam = "cursor";
    private boolean restCursorInHeader;
    private String restNextUrlPath = "";
    private int restPageSize = 100;
    private int restMaxPages = 50;

    // LDAP
    private String ldapUrl = "";
    private String ldapBaseDn = "";
    private String ldapSearchFilter = "(objectClass=computer)";
    private String ldapSearchScope = "SUBTREE";
    private int ldapPageSize = 200;

    // SQL
    private String sqlDbEngine = "POSTGRESQL";
    private String sqlHost = "";
    private int sqlPort = 5432;
    private String sqlDatabaseName = "";
    private String sqlCustomJdbcUrl = "";
    private String sqlQuery = "";
    private int sqlQueryTimeoutSeconds = 30;
    private int sqlMaxRows = 10000;

    // WebSocket
    private String wsUrl = "";
    private String wsRequestMessage = "";
    private String wsResponseMatchField = "";
    private String wsResponseMatchValue = "";

    // Auth
    private String authUsername = "";
    private String authPassword = "";
    private String authToken = "";
    private String authApiKeyName = "";
    private String authApiKeyValue = "";
    private String authApiKeyLocation = "HEADER";
    private String authTokenUrl = "";
    private String authClientId = "";
    private String authClientSecret = "";
    private String authOauthPassword = "";
    private String authScope = "";
    private String authOauthPlacement = "BODY";
    private String authLoginUrl = "";
    private String authLoginMethod = "POST";
    private String authLoginHeadersText = "";
    private String authLoginBodyTemplate = "";
    private String authLoginTokenJsonPath = "$.session_token";
    private String authSessionHeaderName = "Authorization";
    private String authLogoutUrl = "";
    private String authBindDn = "";
    private String authWsMessage = "";

    // Mapping
    private String mapItemsPath = "$";
    private String mapHostnameField = "hostname";
    private String mapFqdnField = "fqdn";
    private String mapSerialNumberField = "serialNumber";
    private String mapMacAddressField = "macAddress";
    private String mapOperatingSystemField = "operatingSystem";
    private String mapSourceStatusField = "status";
    private String mapLastSeenAtField = "lastSeenAt";
    private String mapExternalIdField = "id";
    private String mapLastSeenAtFormat = "ISO_8601";
    private String mapCustomDatePattern = "";
    private String mapTimezone = "UTC";
    private String mapStatusMappingText = "";
    private String mapFilterField = "";
    private String mapFilterEqualsValue = "";

    // Reconciliation & Divergences
    private boolean alertWhenMissingInConnector;
    private boolean alertWhenMissingInAd = true;
    private boolean alertWhenDisabledInAdActiveHere = true;
    private boolean createMachineIfNotFound = true;
    private boolean contributeToInactivity = true;
    private boolean pruneStaleRecords = true;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSourceKey() { return sourceKey; }
    public void setSourceKey(String sourceKey) { this.sourceKey = sourceKey; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public CustomConnectorCategory getCategory() { return category; }
    public void setCategory(CustomConnectorCategory category) { this.category = category; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public CustomConnectorProtocol getProtocol() { return protocol; }
    public void setProtocol(CustomConnectorProtocol protocol) { this.protocol = protocol; }
    public CustomConnectorAuthType getAuthType() { return authType; }
    public void setAuthType(CustomConnectorAuthType authType) { this.authType = authType; }
    public String getExternalUrlTemplate() { return externalUrlTemplate; }
    public void setExternalUrlTemplate(String externalUrlTemplate) { this.externalUrlTemplate = externalUrlTemplate; }
    public int getConnectTimeoutMs() { return connectTimeoutMs; }
    public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }
    public int getReadTimeoutMs() { return readTimeoutMs; }
    public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = readTimeoutMs; }
    public boolean isTrustAllCerts() { return trustAllCerts; }
    public void setTrustAllCerts(boolean trustAllCerts) { this.trustAllCerts = trustAllCerts; }
    public String getRestBaseUrl() { return restBaseUrl; }
    public void setRestBaseUrl(String restBaseUrl) { this.restBaseUrl = restBaseUrl; }
    public String getRestEndpointPath() { return restEndpointPath; }
    public void setRestEndpointPath(String restEndpointPath) { this.restEndpointPath = restEndpointPath; }
    public String getRestHttpMethod() { return restHttpMethod; }
    public void setRestHttpMethod(String restHttpMethod) { this.restHttpMethod = restHttpMethod; }
    public String getRestQueryParamsText() { return restQueryParamsText; }
    public void setRestQueryParamsText(String restQueryParamsText) { this.restQueryParamsText = restQueryParamsText; }
    public String getRestHeadersText() { return restHeadersText; }
    public void setRestHeadersText(String restHeadersText) { this.restHeadersText = restHeadersText; }
    public String getRestRequestBody() { return restRequestBody; }
    public void setRestRequestBody(String restRequestBody) { this.restRequestBody = restRequestBody; }
    public String getRestPaginationType() { return restPaginationType; }
    public void setRestPaginationType(String restPaginationType) { this.restPaginationType = restPaginationType; }
    public String getRestPageParam() { return restPageParam; }
    public void setRestPageParam(String restPageParam) { this.restPageParam = restPageParam; }
    public String getRestSizeParam() { return restSizeParam; }
    public void setRestSizeParam(String restSizeParam) { this.restSizeParam = restSizeParam; }
    public int getRestStartPage() { return restStartPage; }
    public void setRestStartPage(int restStartPage) { this.restStartPage = restStartPage; }
    public String getRestOffsetParam() { return restOffsetParam; }
    public void setRestOffsetParam(String restOffsetParam) { this.restOffsetParam = restOffsetParam; }
    public String getRestCursorPath() { return restCursorPath; }
    public void setRestCursorPath(String restCursorPath) { this.restCursorPath = restCursorPath; }
    public String getRestCursorParam() { return restCursorParam; }
    public void setRestCursorParam(String restCursorParam) { this.restCursorParam = restCursorParam; }
    public boolean isRestCursorInHeader() { return restCursorInHeader; }
    public void setRestCursorInHeader(boolean restCursorInHeader) { this.restCursorInHeader = restCursorInHeader; }
    public String getRestNextUrlPath() { return restNextUrlPath; }
    public void setRestNextUrlPath(String restNextUrlPath) { this.restNextUrlPath = restNextUrlPath; }
    public int getRestPageSize() { return restPageSize; }
    public void setRestPageSize(int restPageSize) { this.restPageSize = restPageSize; }
    public int getRestMaxPages() { return restMaxPages; }
    public void setRestMaxPages(int restMaxPages) { this.restMaxPages = restMaxPages; }
    public String getLdapUrl() { return ldapUrl; }
    public void setLdapUrl(String ldapUrl) { this.ldapUrl = ldapUrl; }
    public String getLdapBaseDn() { return ldapBaseDn; }
    public void setLdapBaseDn(String ldapBaseDn) { this.ldapBaseDn = ldapBaseDn; }
    public String getLdapSearchFilter() { return ldapSearchFilter; }
    public void setLdapSearchFilter(String ldapSearchFilter) { this.ldapSearchFilter = ldapSearchFilter; }
    public String getLdapSearchScope() { return ldapSearchScope; }
    public void setLdapSearchScope(String ldapSearchScope) { this.ldapSearchScope = ldapSearchScope; }
    public int getLdapPageSize() { return ldapPageSize; }
    public void setLdapPageSize(int ldapPageSize) { this.ldapPageSize = ldapPageSize; }
    public String getSqlDbEngine() { return sqlDbEngine; }
    public void setSqlDbEngine(String sqlDbEngine) { this.sqlDbEngine = sqlDbEngine; }
    public String getSqlHost() { return sqlHost; }
    public void setSqlHost(String sqlHost) { this.sqlHost = sqlHost; }
    public int getSqlPort() { return sqlPort; }
    public void setSqlPort(int sqlPort) { this.sqlPort = sqlPort; }
    public String getSqlDatabaseName() { return sqlDatabaseName; }
    public void setSqlDatabaseName(String sqlDatabaseName) { this.sqlDatabaseName = sqlDatabaseName; }
    public String getSqlCustomJdbcUrl() { return sqlCustomJdbcUrl; }
    public void setSqlCustomJdbcUrl(String sqlCustomJdbcUrl) { this.sqlCustomJdbcUrl = sqlCustomJdbcUrl; }
    public String getSqlQuery() { return sqlQuery; }
    public void setSqlQuery(String sqlQuery) { this.sqlQuery = sqlQuery; }
    public int getSqlQueryTimeoutSeconds() { return sqlQueryTimeoutSeconds; }
    public void setSqlQueryTimeoutSeconds(int sqlQueryTimeoutSeconds) { this.sqlQueryTimeoutSeconds = sqlQueryTimeoutSeconds; }
    public int getSqlMaxRows() { return sqlMaxRows; }
    public void setSqlMaxRows(int sqlMaxRows) { this.sqlMaxRows = sqlMaxRows; }
    public String getWsUrl() { return wsUrl; }
    public void setWsUrl(String wsUrl) { this.wsUrl = wsUrl; }
    public String getWsRequestMessage() { return wsRequestMessage; }
    public void setWsRequestMessage(String wsRequestMessage) { this.wsRequestMessage = wsRequestMessage; }
    public String getWsResponseMatchField() { return wsResponseMatchField; }
    public void setWsResponseMatchField(String wsResponseMatchField) { this.wsResponseMatchField = wsResponseMatchField; }
    public String getWsResponseMatchValue() { return wsResponseMatchValue; }
    public void setWsResponseMatchValue(String wsResponseMatchValue) { this.wsResponseMatchValue = wsResponseMatchValue; }
    public String getAuthUsername() { return authUsername; }
    public void setAuthUsername(String authUsername) { this.authUsername = authUsername; }
    public String getAuthPassword() { return authPassword; }
    public void setAuthPassword(String authPassword) { this.authPassword = authPassword; }
    public String getAuthToken() { return authToken; }
    public void setAuthToken(String authToken) { this.authToken = authToken; }
    public String getAuthApiKeyName() { return authApiKeyName; }
    public void setAuthApiKeyName(String authApiKeyName) { this.authApiKeyName = authApiKeyName; }
    public String getAuthApiKeyValue() { return authApiKeyValue; }
    public void setAuthApiKeyValue(String authApiKeyValue) { this.authApiKeyValue = authApiKeyValue; }
    public String getAuthApiKeyLocation() { return authApiKeyLocation; }
    public void setAuthApiKeyLocation(String authApiKeyLocation) { this.authApiKeyLocation = authApiKeyLocation; }
    public String getAuthTokenUrl() { return authTokenUrl; }
    public void setAuthTokenUrl(String authTokenUrl) { this.authTokenUrl = authTokenUrl; }
    public String getAuthClientId() { return authClientId; }
    public void setAuthClientId(String authClientId) { this.authClientId = authClientId; }
    public String getAuthClientSecret() { return authClientSecret; }
    public void setAuthClientSecret(String authClientSecret) { this.authClientSecret = authClientSecret; }
    public String getAuthOauthPassword() { return authOauthPassword; }
    public void setAuthOauthPassword(String authOauthPassword) { this.authOauthPassword = authOauthPassword; }
    public String getAuthScope() { return authScope; }
    public void setAuthScope(String authScope) { this.authScope = authScope; }
    public String getAuthOauthPlacement() { return authOauthPlacement; }
    public void setAuthOauthPlacement(String authOauthPlacement) { this.authOauthPlacement = authOauthPlacement; }
    public String getAuthLoginUrl() { return authLoginUrl; }
    public void setAuthLoginUrl(String authLoginUrl) { this.authLoginUrl = authLoginUrl; }
    public String getAuthLoginMethod() { return authLoginMethod; }
    public void setAuthLoginMethod(String authLoginMethod) { this.authLoginMethod = authLoginMethod; }
    public String getAuthLoginHeadersText() { return authLoginHeadersText; }
    public void setAuthLoginHeadersText(String authLoginHeadersText) { this.authLoginHeadersText = authLoginHeadersText; }
    public String getAuthLoginBodyTemplate() { return authLoginBodyTemplate; }
    public void setAuthLoginBodyTemplate(String authLoginBodyTemplate) { this.authLoginBodyTemplate = authLoginBodyTemplate; }
    public String getAuthLoginTokenJsonPath() { return authLoginTokenJsonPath; }
    public void setAuthLoginTokenJsonPath(String authLoginTokenJsonPath) { this.authLoginTokenJsonPath = authLoginTokenJsonPath; }
    public String getAuthSessionHeaderName() { return authSessionHeaderName; }
    public void setAuthSessionHeaderName(String authSessionHeaderName) { this.authSessionHeaderName = authSessionHeaderName; }
    public String getAuthLogoutUrl() { return authLogoutUrl; }
    public void setAuthLogoutUrl(String authLogoutUrl) { this.authLogoutUrl = authLogoutUrl; }
    public String getAuthBindDn() { return authBindDn; }
    public void setAuthBindDn(String authBindDn) { this.authBindDn = authBindDn; }
    public String getAuthWsMessage() { return authWsMessage; }
    public void setAuthWsMessage(String authWsMessage) { this.authWsMessage = authWsMessage; }
    public String getMapItemsPath() { return mapItemsPath; }
    public void setMapItemsPath(String mapItemsPath) { this.mapItemsPath = mapItemsPath; }
    public String getMapHostnameField() { return mapHostnameField; }
    public void setMapHostnameField(String mapHostnameField) { this.mapHostnameField = mapHostnameField; }
    public String getMapFqdnField() { return mapFqdnField; }
    public void setMapFqdnField(String mapFqdnField) { this.mapFqdnField = mapFqdnField; }
    public String getMapSerialNumberField() { return mapSerialNumberField; }
    public void setMapSerialNumberField(String mapSerialNumberField) { this.mapSerialNumberField = mapSerialNumberField; }
    public String getMapMacAddressField() { return mapMacAddressField; }
    public void setMapMacAddressField(String mapMacAddressField) { this.mapMacAddressField = mapMacAddressField; }
    public String getMapOperatingSystemField() { return mapOperatingSystemField; }
    public void setMapOperatingSystemField(String mapOperatingSystemField) { this.mapOperatingSystemField = mapOperatingSystemField; }
    public String getMapSourceStatusField() { return mapSourceStatusField; }
    public void setMapSourceStatusField(String mapSourceStatusField) { this.mapSourceStatusField = mapSourceStatusField; }
    public String getMapLastSeenAtField() { return mapLastSeenAtField; }
    public void setMapLastSeenAtField(String mapLastSeenAtField) { this.mapLastSeenAtField = mapLastSeenAtField; }
    public String getMapExternalIdField() { return mapExternalIdField; }
    public void setMapExternalIdField(String mapExternalIdField) { this.mapExternalIdField = mapExternalIdField; }
    public String getMapLastSeenAtFormat() { return mapLastSeenAtFormat; }
    public void setMapLastSeenAtFormat(String mapLastSeenAtFormat) { this.mapLastSeenAtFormat = mapLastSeenAtFormat; }
    public String getMapCustomDatePattern() { return mapCustomDatePattern; }
    public void setMapCustomDatePattern(String mapCustomDatePattern) { this.mapCustomDatePattern = mapCustomDatePattern; }
    public String getMapTimezone() { return mapTimezone; }
    public void setMapTimezone(String mapTimezone) { this.mapTimezone = mapTimezone; }
    public String getMapStatusMappingText() { return mapStatusMappingText; }
    public void setMapStatusMappingText(String mapStatusMappingText) { this.mapStatusMappingText = mapStatusMappingText; }
    public String getMapFilterField() { return mapFilterField; }
    public void setMapFilterField(String mapFilterField) { this.mapFilterField = mapFilterField; }
    public String getMapFilterEqualsValue() { return mapFilterEqualsValue; }
    public void setMapFilterEqualsValue(String mapFilterEqualsValue) { this.mapFilterEqualsValue = mapFilterEqualsValue; }
    public boolean isAlertWhenMissingInConnector() { return alertWhenMissingInConnector; }
    public void setAlertWhenMissingInConnector(boolean alertWhenMissingInConnector) { this.alertWhenMissingInConnector = alertWhenMissingInConnector; }
    public boolean isAlertWhenMissingInAd() { return alertWhenMissingInAd; }
    public void setAlertWhenMissingInAd(boolean alertWhenMissingInAd) { this.alertWhenMissingInAd = alertWhenMissingInAd; }
    public boolean isAlertWhenDisabledInAdActiveHere() { return alertWhenDisabledInAdActiveHere; }
    public void setAlertWhenDisabledInAdActiveHere(boolean alertWhenDisabledInAdActiveHere) { this.alertWhenDisabledInAdActiveHere = alertWhenDisabledInAdActiveHere; }
    public boolean isCreateMachineIfNotFound() { return createMachineIfNotFound; }
    public void setCreateMachineIfNotFound(boolean createMachineIfNotFound) { this.createMachineIfNotFound = createMachineIfNotFound; }
    public boolean isContributeToInactivity() { return contributeToInactivity; }
    public void setContributeToInactivity(boolean contributeToInactivity) { this.contributeToInactivity = contributeToInactivity; }
    public boolean isPruneStaleRecords() { return pruneStaleRecords; }
    public void setPruneStaleRecords(boolean pruneStaleRecords) { this.pruneStaleRecords = pruneStaleRecords; }
}
