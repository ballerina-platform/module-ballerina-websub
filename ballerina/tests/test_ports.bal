// Copyright (c) 2024, WSO2 LLC. (http://www.wso2.com).
//
// WSO2 LLC. licenses this file to you under the Apache License,
// Version 2.0 (the "License"); you may not use this file except
// in compliance with the License.
// You may obtain a copy of the License at
//
// http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing,
// software distributed under the License is distributed on an
// "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
// KIND, either express or implied.  See the License for the
// specific language governing permissions and limitations
// under the License.

// Ports related to subscriber services
const int BASE_PORT = 9400;
const int BASIC_SUB_PORT = BASE_PORT + 1;
const int SUB_WITH_DFLT_METHODS_PORT = BASE_PORT + 2;
const int SUB_WITH_ADDITIONAL_ERRDETAILS_PORT = BASE_PORT + 3;
const int SUB_WITH_OPT_TARGET_PORT = BASE_PORT + 4;
const int SSL_ENABLED_SUB_PORT = BASE_PORT + 5;
const int MULTIPLE_SUB_ATTACH_PORT = BASE_PORT + 6;
const int MANUAL_SUB_ATTACH_PORT = BASE_PORT + 7;
const int CONTENT_VERIFY_SUB_PORT = BASE_PORT + 8;
const int SUB_WITH_ERROR_RTRN_PORT = BASE_PORT + 9;
const int SUB_UTILS_PORT = BASE_PORT + 10;
const int UNSUB_SUB_PORT = BASE_PORT + 11;
const int ISOLATED_SUB_PORT = BASE_PORT + 12;
const int SUB_WITH_RO_PARAMS_PORT = BASE_PORT + 13;
const int SUB_INIT_RCS_DISCOVERY_PORT = BASE_PORT + 14;
const int SUB_INIT_FAILURE_PORT = BASE_PORT + 15;
const int OBS_SUB_PORT = BASE_PORT + 16;
const int OBS_NO_HANDLER_SUB_PORT = BASE_PORT + 17;
const int OBS_FAILED_SUB_PORT = BASE_PORT + 18;
const int OBS_ERROR_SUB_PORT = BASE_PORT + 19;
const int OBS_NO_TARGET_SUB_PORT = BASE_PORT + 20;

// Ports related to hub services
const int COMMON_HUB_SVC_PORT = 9500;
const int OBS_HUB_PORT = COMMON_HUB_SVC_PORT + 1;
// nothing listens on this port
const int OBS_DOWN_HUB_PORT = COMMON_HUB_SVC_PORT + 2;
