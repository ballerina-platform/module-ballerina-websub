/*
 * Copyright (c) 2026, WSO2 LLC. (https://www.wso2.com).
 *
 * WSO2 LLC. licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package io.ballerina.stdlib.websub;

import io.ballerina.runtime.api.utils.StringUtils;
import org.testng.Assert;
import org.testng.annotations.Test;

/**
 * Tests the reading of the verification parameters of a subscription.
 */
public class NativeSubscriptionObserverTest {

    @Test
    public void testLeaseSecondsParameter() {
        Assert.assertEquals(NativeSubscriptionObserver.parseLeaseSeconds(StringUtils.fromString("100")),
                Long.valueOf(100));
        Assert.assertEquals(NativeSubscriptionObserver.parseLeaseSeconds(StringUtils.fromString(" 5 ")),
                Long.valueOf(5));
        Assert.assertNull(NativeSubscriptionObserver.parseLeaseSeconds(StringUtils.fromString("ten")));
        Assert.assertNull(NativeSubscriptionObserver.parseLeaseSeconds(StringUtils.fromString("-1")));
        Assert.assertNull(NativeSubscriptionObserver.parseLeaseSeconds(null));
    }
}
