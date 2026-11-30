# Changelog
This file contains all the notable changes done to the Ballerina WebSub package through the releases.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Add event-integration metrics for received notifications and subscription leases
- Make the subscriber handler span a child of the content distribution request span

### Changed
- Move to Ballerina Swan Lake Update 14 (2201.14.2)

## [2.16.1] - 2026-10-16

### Changed
- [[#9301] Regroup standard library packages under new Area categories](https://github.com/ballerina-platform/ballerina-library/issues/9301)

## [2.16.0] - 2026-10-13

### Changed
- [[#9132] Updated Keywords and Reformat README for Connector Store Discoverability](https://github.com/ballerina-platform/ballerina-library/issues/9132)

## [2.15.0] - 2026-03-12

### Added
- [Introduce a mechanism to notify subscribers when there is an when invoking the `onSubscriptionIntentVerified` method on `hub`](https://github.com/ballerina-platform/ballerina-library/issues/8681)

## [2.13.1] - 2025-03-05

### Fixed
- [Content type is not properly resolved in received HTTP request for `onEventNotification`](https://github.com/ballerina-platform/ballerina-library/issues/7666)

## [2.11.0] - 2024-05-03

### Fixed
- [`websub` compiler plugin does not allow listener port to be a pre-defined variable](https://github.com/ballerina-platform/ballerina-library/issues/6339)

## [2.10.0] - 2023-09-18

### Added
- [Introduce new `ClientConfiguration` record to be used for `websub:SubscriptionClient` and `websub:DiscoveryService`](https://github.com/ballerina-platform/ballerina-standard-library/issues/4706)

### Changed
- [Make some of the Java classes proper utility classes](https://github.com/ballerina-platform/ballerina-standard-library/issues/4927)

## [2.9.1] - 2023-09-14

### Added
- [Add support to send custom parameters in the subscription request](https://github.com/ballerina-platform/ballerina-standard-library/issues/4795)

## [2.5.0] - 2022-11-30

### Fixed
- [`topic` URL is not properly encoded when sending the subscription request](https://github.com/ballerina-platform/ballerina-standard-library/issues/2941)
- [WebSub subscriber service results in panic with `service path not found`](https://github.com/ballerina-platform/ballerina-standard-library/issues/2882)
- [Compiler plugin allows passing an HTTP listener with configs to listener init](https://github.com/ballerina-platform/ballerina-standard-library/issues/2782)

### Changed
- [API Docs Updated](https://github.com/ballerina-platform/ballerina-standard-library/issues/3463)

## [2.3.0] - 2022-05-30

### Fixed
- [Incorporate compiler-plugin code-generators to unique service path generation logic](https://github.com/ballerina-platform/ballerina-standard-library/issues/2487)
- [Cannot run `websub:SubscriberService` by providing the callback URL without providing the service-path](https://github.com/ballerina-platform/ballerina-standard-library/issues/2932)

## [2.2.0] - 2022-01-29

### Added
- [Add code-actions to generate `websub:SubscriberService` template](https://github.com/ballerina-platform/ballerina-standard-library/issues/2594)

## [2.2.0] - 2022-01-29

### Added
- [WebSub/WebSubHub should support `readonly` parameters for remote methods](https://github.com/ballerina-platform/ballerina-standard-library/issues/2604)

## [2.1.0] - 2021-12-14

### Fixed
- [Notify user of Subscription denial from the `hub` when `onSubscriptionDenied` is not implemented](https://github.com/ballerina-platform/ballerina-standard-library/issues/2448)  

## [2.0.1] - 2021-11-19

### Changed
- [Generated unique-service-path should not be changed after compilation](https://github.com/ballerina-platform/ballerina-standard-library/issues/1813)
- [Mark WebSub Service type as distinct](https://github.com/ballerina-platform/ballerina-standard-library/issues/2398)

## [2.0.0] - 2021-10-09

### Fixed
- [WebSub subscriber will not unsubscribe from the `hub` when terminated](https://github.com/ballerina-platform/ballerina-standard-library/issues/1843)

## [0.2.0.beta.2]  - 2021-07-06

### Fixed
- [Log error when return from the remote method leads to an error](https://github.com/ballerina-platform/ballerina-standard-library/issues/1450)
- [WebSubHub Compiler Plugin does not allow additional methods inside service declaration](https://github.com/ballerina-platform/ballerina-standard-library/issues/1417)
- [Util method to retrieve HTTP Headers from `onEventNotification` payload](https://github.com/ballerina-platform/ballerina-standard-library/issues/1484)
- [Return only module specific errors from public APIs](https://github.com/ballerina-platform/ballerina-standard-library/issues/1487)

## [1.2.0-beta.1] - 2021-05-06

### Changed
- [Make HTTP Service Class Isolated in WebSub](https://github.com/ballerina-platform/ballerina-standard-library/issues/1389)

### Fixed
- [Fix the listener initialization with inline configs compiler plugin error](https://github.com/ballerina-platform/ballerina-standard-library/issues/1304)

## [1.2.0-alpha8] - 2021-04-22
### Added
- [Add compiler plugin to validate wesub:SubscriberService.](https://github.com/ballerina-platform/ballerina-standard-library/issues/1099)

## [1.2.0-alpha7] - 2021-04-02
### Added
- [Add reusable WebSub common responses.](https://github.com/ballerina-platform/ballerina-standard-library/issues/1183)

### Fixed
- [Fix issue in url-encoded content retrieval.](https://github.com/ballerina-platform/ballerina-standard-library/issues/1106)
